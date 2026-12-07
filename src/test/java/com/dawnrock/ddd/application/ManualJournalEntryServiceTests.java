package com.dawnrock.ddd.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.tuple;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.dawnrock.ddd.adapter.out.persistence.PersistenceTestAdapters;
import com.dawnrock.ddd.domain.model.CheckingAccountRepository;
import com.dawnrock.ddd.domain.model.EntryNotReversibleException;
import com.dawnrock.ddd.domain.model.InvalidJournalEntryException;
import com.dawnrock.ddd.domain.model.JournalEntry;
import com.dawnrock.ddd.domain.model.JournalEntryRepository;
import com.dawnrock.ddd.domain.model.JournalSource;
import com.dawnrock.ddd.domain.model.MonetaryAmount;
import com.dawnrock.ddd.domain.model.MoneyDeposited;
import com.dawnrock.ddd.support.TestAccounts;

/** Los casos de uso de los asientos manuales del libro mayor (#260): asentar, anular y listar, solo el administrador. */
class ManualJournalEntryServiceTests {

    private static final Instant NOW = Instant.parse("2026-12-06T10:00:00Z");
    private static final Caller ADMIN = Caller.administrator("admin");
    private static final BigDecimal TEN = new BigDecimal("10.00");

    private JournalEntryRepository journal;
    private CheckingAccountRepository accounts;
    private GeneralLedgerService service;

    @BeforeEach
    void setUp() {
        journal = PersistenceTestAdapters.journal();
        accounts = PersistenceTestAdapters.accounts();
        service = newService(journal);
    }

    /** Un reloj que avanza un segundo cada vez que se mira, desde {@code NOW}: cada asiento tiene su instante. */
    private static final class TickingClock extends Clock {

        private final AtomicLong seconds = new AtomicLong();

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return NOW.plusSeconds(seconds.getAndIncrement());
        }
    }

    private GeneralLedgerService newService(JournalEntryRepository repository) {
        return newService(repository, new TickingClock());
    }

    private GeneralLedgerService newService(JournalEntryRepository repository, Clock clock) {
        return new GeneralLedgerService(repository, accounts, PersistenceTestAdapters.unitOfWork(), clock);
    }

    private static PostManualEntryCommand cashDifference() {
        return PostManualEntryCommand.of("Diferencia de caja del arqueo",
                ManualLineCommand.of("OPERATING_EXPENSES", "DEBIT", TEN), ManualLineCommand.of("CASH", "CREDIT", TEN));
    }

    @Test
    @DisplayName("El administrador asienta un ajuste: queda guardado con su motivo, su autor y el instante del reloj")
    void theAdministratorPostsAnAdjustment() {
        ManualEntrySummary posted = service.post(ADMIN, cashDifference());

        assertThat(posted.kind()).isEqualTo("MANUAL");
        assertThat(posted.postedBy()).isEqualTo("admin");
        assertThat(posted.reason()).isEqualTo("Diferencia de caja del arqueo");
        assertThat(posted.bookedAt()).isEqualTo(NOW);
        assertThat(posted.reverses()).isEmpty();
        assertThat(posted.reversedBy()).isEmpty();
        assertThat(posted.reversible()).isTrue();
        assertThat(posted.lines()).containsExactly(
                new ManualLineSummary("OPERATING_EXPENSES", "DEBIT", new BigDecimal("10.00"), Optional.empty(),
                        Optional.empty()),
                new ManualLineSummary("CASH", "CREDIT", new BigDecimal("10.00"), Optional.empty(),
                        Optional.empty()));
        assertThat(journal.findById(posted.id())).isPresent();
    }

    @Test
    @DisplayName("Una línea de la posición en divisa lleva su importe y su divisa hasta el resumen")
    void aPositionLineKeepsItsForeignAmountAndCurrency() {
        ManualEntrySummary posted = service.post(ADMIN, PostManualEntryCommand.of("Ajuste de la posición",
                new ManualLineCommand("FOREIGN_CURRENCY_POSITION", "DEBIT", new BigDecimal("117.00"),
                        Optional.of(new BigDecimal("100")), Optional.of("GBP")),
                ManualLineCommand.of("BANK_EQUITY", "CREDIT", new BigDecimal("117.00"))));

        assertThat(posted.lines().get(0).foreignAmount()).contains(new BigDecimal("100.00"));
        assertThat(posted.lines().get(0).foreignCurrency()).contains("GBP");
    }

    @Test
    @DisplayName("Un asiento que incumple R43 se rechaza con su código y no se guarda nada")
    void anEntryThatBreaksR43IsRejectedAndNothingIsSaved() {
        PostManualEntryCommand unbalanced = PostManualEntryCommand.of("Ajuste",
                ManualLineCommand.of("OPERATING_EXPENSES", "DEBIT", TEN),
                ManualLineCommand.of("CASH", "CREDIT", new BigDecimal("9.99")));
        PostManualEntryCommand onePosition = PostManualEntryCommand.of("Ajuste",
                ManualLineCommand.of("FOREIGN_CURRENCY_POSITION", "DEBIT", TEN),
                ManualLineCommand.of("CASH", "CREDIT", TEN));
        PostManualEntryCommand foreignInEuros = PostManualEntryCommand.of("Ajuste",
                new ManualLineCommand("FOREIGN_CURRENCY_POSITION", "DEBIT", TEN, Optional.of(TEN),
                        Optional.of("EUR")),
                ManualLineCommand.of("CASH", "CREDIT", TEN));
        PostManualEntryCommand singleLine = new PostManualEntryCommand("Ajuste",
                List.of(ManualLineCommand.of("CASH", "CREDIT", TEN)));

        assertPostRejected(unbalanced, "error.journal-entry.unbalanced");
        assertPostRejected(onePosition, "error.journal-entry.foreign-amount");
        assertPostRejected(foreignInEuros, "error.journal-entry.foreign-amount");
        assertPostRejected(singleLine, "error.journal-entry.lines");
        assertThat(journal.findAll()).isEmpty();
    }

    private void assertPostRejected(PostManualEntryCommand command, String code) {
        assertThatExceptionOfType(InvalidJournalEntryException.class)
                .isThrownBy(() -> service.post(ADMIN, command))
                .satisfies(error -> assertThat(error.messageCode()).isEqualTo(code));
    }

    @Test
    @DisplayName("El administrador anula un asiento manual: la anulación lleva su motivo y su autor, y enlaza con el original")
    void theAdministratorReversesAManualEntry() {
        ManualEntrySummary posted = service.post(ADMIN, cashDifference());

        ManualEntrySummary reversal = service.reverse(Caller.administrator("other-admin"),
                new ReverseEntryCommand(posted.id(), "Error al teclear"));

        assertThat(reversal.kind()).isEqualTo("REVERSAL");
        assertThat(reversal.postedBy()).isEqualTo("other-admin");
        assertThat(reversal.reason()).isEqualTo("Error al teclear");
        assertThat(reversal.reverses()).contains(posted.id());
        assertThat(reversal.reversedBy()).isEmpty();
        assertThat(reversal.reversible()).isFalse();
        assertThat(reversal.lines()).extracting(ManualLineSummary::account, ManualLineSummary::side)
                .containsExactly(tuple("OPERATING_EXPENSES", "CREDIT"), tuple("CASH", "DEBIT"));
        assertThat(journal.findAll()).hasSize(2);
    }

    @Test
    @DisplayName("Una segunda anulación del mismo asiento se rechaza como ya anulada")
    void aSecondReversalIsRejectedAsAlreadyReversed() {
        ManualEntrySummary posted = service.post(ADMIN, cashDifference());
        service.reverse(ADMIN, new ReverseEntryCommand(posted.id(), "Primera"));

        assertThatExceptionOfType(EntryNotReversibleException.class)
                .isThrownBy(() -> service.reverse(ADMIN, new ReverseEntryCommand(posted.id(), "Segunda")))
                .satisfies(error -> assertThat(error.messageCode()).isEqualTo("error.journal-entry.already-reversed"));
        assertThat(journal.findAll()).hasSize(2);
    }

    @Test
    @DisplayName("Dos anulaciones simultáneas: la que pierde la carrera del índice único también es ya anulada, no un error")
    void twoSimultaneousReversalsEndAsAlreadyReversed() {
        ManualEntrySummary posted = service.post(ADMIN, cashDifference());
        service.reverse(ADMIN, new ReverseEntryCommand(posted.id(), "Primera"));
        // La segunda comprobó existsFor antes de que la primera guardara: lo simula un repositorio que dice que no
        GeneralLedgerService racing = newService(new JournalEntryRepository() {
            @Override
            public JournalEntry save(JournalEntry entry) {
                return journal.save(entry);
            }

            @Override
            public boolean existsFor(JournalSource source) {
                return source.kind() != JournalSource.Kind.REVERSAL && journal.existsFor(source);
            }

            @Override
            public Optional<JournalEntry> findById(UUID id) {
                return journal.findById(id);
            }

            @Override
            public List<JournalEntry> findAll() {
                return journal.findAll();
            }
        });

        assertThatExceptionOfType(EntryNotReversibleException.class)
                .isThrownBy(() -> racing.reverse(ADMIN, new ReverseEntryCommand(posted.id(), "Segunda")))
                .satisfies(error -> assertThat(error.messageCode()).isEqualTo("error.journal-entry.already-reversed"));
        assertThat(journal.findAll()).hasSize(2);
    }

    @Test
    @DisplayName("Un asiento que no existe se rechaza como no encontrado")
    void anUnknownEntryIsRejectedAsNotFound() {
        UUID unknown = UUID.randomUUID();

        assertThatExceptionOfType(JournalEntryNotFoundException.class)
                .isThrownBy(() -> service.reverse(ADMIN, new ReverseEntryCommand(unknown, "Error")))
                .satisfies(error -> {
                    assertThat(error.messageCode()).isEqualTo("error.journal-entry.not-found");
                    assertThat(error.messageArguments()).containsExactly(unknown.toString());
                });
    }

    @Test
    @DisplayName("Un asiento automático y una anulación no se anulan")
    void anAutomaticEntryAndAReversalCannotBeReversed() {
        MoneyDeposited deposit = new MoneyDeposited(UUID.randomUUID(), UUID.randomUUID(),
                MonetaryAmount.euros("50.00"), NOW);
        service.book(deposit);
        UUID automatic = journal.findAll().get(0).id();
        ManualEntrySummary posted = service.post(ADMIN, cashDifference());
        ManualEntrySummary reversal = service.reverse(ADMIN, new ReverseEntryCommand(posted.id(), "Error"));

        for (UUID id : List.of(automatic, reversal.id())) {
            assertThatExceptionOfType(EntryNotReversibleException.class)
                    .isThrownBy(() -> service.reverse(ADMIN, new ReverseEntryCommand(id, "Otra vez")))
                    .satisfies(error -> assertThat(error.messageCode()).isEqualTo("error.journal-entry.not-manual"));
        }
    }

    @Test
    @DisplayName("Un cliente no puede asentar, anular ni listar asientos manuales, y no se guarda nada")
    void aCustomerCannotPostReverseOrList() {
        Caller customer = Caller.customer("ada");
        ManualEntrySummary posted = service.post(ADMIN, cashDifference());

        assertThatExceptionOfType(ForbiddenOperationException.class)
                .isThrownBy(() -> service.post(customer, cashDifference()))
                .satisfies(error -> assertThat(error.messageCode()).isEqualTo("error.forbidden.journal-entries"));
        assertThatExceptionOfType(ForbiddenOperationException.class).isThrownBy(
                () -> service.reverse(customer, new ReverseEntryCommand(posted.id(), "Error")))
                .satisfies(error -> assertThat(error.messageCode()).isEqualTo("error.forbidden.journal-entries"));
        assertThatExceptionOfType(ForbiddenOperationException.class)
                .isThrownBy(() -> service.manualEntries(customer))
                .satisfies(error -> assertThat(error.messageCode()).isEqualTo("error.forbidden.general-ledger"));
        assertThat(journal.findAll()).hasSize(1);
    }

    @Test
    @DisplayName("La lista va del más reciente al más antiguo, sin los asientos automáticos, con los enlaces entre asiento y anulación")
    void theListIsNewestFirstWithTheLinksAndWithoutAutomaticEntries() {
        service.book(new MoneyDeposited(UUID.randomUUID(), UUID.randomUUID(), MonetaryAmount.euros("50.00"), NOW));
        ManualEntrySummary first = service.post(ADMIN, cashDifference());
        ManualEntrySummary second = service.post(ADMIN, cashDifference());
        ManualEntrySummary reversal = service.reverse(ADMIN, new ReverseEntryCommand(first.id(), "Error"));

        List<ManualEntrySummary> list = service.manualEntries(ADMIN);

        assertThat(list).hasSize(3);
        assertThat(list).extracting(ManualEntrySummary::id).containsExactlyInAnyOrder(first.id(), second.id(),
                reversal.id());
        assertThat(list).extracting(ManualEntrySummary::bookedAt).isSortedAccordingTo(Comparator.reverseOrder());
        ManualEntrySummary listedFirst = list.stream().filter(e -> e.id().equals(first.id())).findFirst().orElseThrow();
        ManualEntrySummary listedSecond = list.stream().filter(e -> e.id().equals(second.id())).findFirst().orElseThrow();
        ManualEntrySummary listedReversal = list.stream().filter(e -> e.id().equals(reversal.id())).findFirst()
                .orElseThrow();
        assertThat(listedFirst.reversedBy()).contains(reversal.id());
        assertThat(listedFirst.reversible()).isFalse();
        assertThat(listedSecond.reversedBy()).isEmpty();
        assertThat(listedSecond.reversible()).isTrue();
        assertThat(listedReversal.reverses()).contains(first.id());
    }

    @Test
    @DisplayName("Con el mismo instante, el orden es por id, del mayor al menor, y estable")
    void withTheSameInstantTheOrderIsByIdDescending() {
        GeneralLedgerService frozen = newService(journal, Clock.fixed(NOW, ZoneOffset.UTC));
        ManualEntrySummary a = frozen.post(ADMIN, cashDifference());
        ManualEntrySummary b = frozen.post(ADMIN, cashDifference());

        assertThat(frozen.manualEntries(ADMIN)).extracting(ManualEntrySummary::id)
                .isSortedAccordingTo(Comparator.<UUID>reverseOrder())
                .containsExactlyInAnyOrder(a.id(), b.id());
    }

    @Test
    @DisplayName("Sin asientos manuales la lista está vacía")
    void withoutManualEntriesTheListIsEmpty() {
        assertThat(service.manualEntries(ADMIN)).isEmpty();
    }

    @Test
    @DisplayName("El resumen incluye los gastos y los fondos propios, y sigue conciliado (R42) tras asentar y tras anular")
    void theSummaryHasTheTwoNewTotalsAndStaysReconciled() {
        var ada = TestAccounts.anAccount().initialDeposit("100.00").open();
        accounts.save(ada);
        service.book(new MoneyDeposited(ada.id(), UUID.randomUUID(), MonetaryAmount.euros("100.00"), NOW));
        service.post(ADMIN, PostManualEntryCommand.of("Aportación de capital",
                ManualLineCommand.of("CASH", "DEBIT", new BigDecimal("1000.00")),
                ManualLineCommand.of("BANK_EQUITY", "CREDIT", new BigDecimal("1000.00"))));
        ManualEntrySummary difference = service.post(ADMIN, cashDifference());

        LedgerTotals posted = service.summary(ADMIN).total();

        assertThat(posted.operatingExpenses()).isEqualByComparingTo("10.00");
        assertThat(posted.bankEquity()).isEqualByComparingTo("1000.00");
        assertThat(posted.cash()).isEqualByComparingTo("1090.00");
        assertThat(posted.reconciled()).isTrue();
        assertThat(posted.debits()).isEqualByComparingTo(posted.credits());

        service.reverse(ADMIN, new ReverseEntryCommand(difference.id(), "Error"));
        LedgerTotals reversed = service.summary(ADMIN).total();

        assertThat(reversed.operatingExpenses()).isEqualByComparingTo("0.00");
        assertThat(reversed.cash()).isEqualByComparingTo("1100.00");
        assertThat(reversed.entries()).isEqualTo(4);
        assertThat(reversed.reconciled()).isTrue();
    }
}
