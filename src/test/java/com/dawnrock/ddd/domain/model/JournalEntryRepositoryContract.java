package com.dawnrock.ddd.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Currency;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Contrato del puerto {@link JournalEntryRepository}: lo que cumple cualquier implementación. Cada adaptador lo hereda
 * con un test que crea un repositorio vacío. Compara por contenido, no por referencia.
 */
public abstract class JournalEntryRepositoryContract {

    protected static final UUID ACCOUNT = UUID.randomUUID();
    protected static final Instant NOW = Instant.parse("2026-12-06T10:00:00Z");

    protected JournalEntryRepository repository;

    /** Un repositorio vacío, nuevo en cada test. */
    protected abstract JournalEntryRepository createRepository();

    @BeforeEach
    void createEmptyRepository() {
        repository = createRepository();
    }

    protected static JournalEntry aDeposit(String amount, Instant when) {
        return JournalEntry.forDeposit(
                new MoneyDeposited(ACCOUNT, UUID.randomUUID(), MonetaryAmount.euros(amount), when));
    }

    protected static JournalEntry anExchange() {
        return JournalEntry.forCurrencyExchange(new CurrencyExchanged(ACCOUNT, UUID.randomUUID(),
                new MonetaryAmount(new BigDecimal("100.00"), Currency.getInstance("GBP")), new BigDecimal("1.17"),
                new BigDecimal("1.16415000"), MonetaryAmount.euros("117.00"), MonetaryAmount.euros("116.42"),
                MonetaryAmount.euros("0.58"), NOW));
    }

    @Test
    @DisplayName("Un asiento guardado se recupera con sus líneas en orden y el importe en divisa de la posición")
    void aSavedEntryIsFoundWithItsLinesInOrder() {
        JournalEntry exchange = anExchange();

        repository.save(exchange);

        JournalEntry found = repository.findAll().get(0);
        assertThat(found).isEqualTo(exchange);
        assertThat(found.source()).isEqualTo(exchange.source());
        assertThat(found.customerAccount()).contains(ACCOUNT);
        assertThat(found.bookedAt()).isEqualTo(NOW);
        assertThat(found.lines()).containsExactlyElementsOf(exchange.lines());
        assertThat(found.lines().get(0).foreignAmount()).isPresent();
    }

    @Test
    @DisplayName("Sin asientos, findAll devuelve una lista vacía")
    void withoutEntriesFindAllIsEmpty() {
        assertThat(repository.findAll()).isEmpty();
    }

    @Test
    @DisplayName("findAll devuelve los asientos en el orden en que se asentaron")
    void findAllReturnsTheEntriesInTheOrderTheyWereBooked() {
        JournalEntry later = aDeposit("20.00", NOW.plusSeconds(60));
        JournalEntry earlier = aDeposit("10.00", NOW);
        repository.save(later);
        repository.save(earlier);

        assertThat(repository.findAll()).containsExactly(earlier, later);
    }

    @Test
    @DisplayName("existsFor dice si ya hay un asiento de ese suceso")
    void existsForTellsWhetherTheSourceIsAlreadyBooked() {
        JournalEntry deposit = aDeposit("10.00", NOW);
        repository.save(deposit);

        assertThat(repository.existsFor(deposit.source())).isTrue();
        assertThat(repository.existsFor(new JournalSource(JournalSource.Kind.WITHDRAWAL, deposit.source().id())))
                .isFalse();
        assertThat(repository.existsFor(new JournalSource(JournalSource.Kind.DEPOSIT, UUID.randomUUID()))).isFalse();
    }

    protected static JournalEntry aManualEntry(Instant when) {
        return JournalEntry.postManual(List.of(
                JournalLine.debit(LedgerAccount.FOREIGN_CURRENCY_POSITION, MonetaryAmount.euros("117.00"),
                        new MonetaryAmount(new BigDecimal("100.00"), Currency.getInstance("GBP"))),
                JournalLine.credit(LedgerAccount.CASH, MonetaryAmount.euros("100.00")),
                JournalLine.credit(LedgerAccount.BANK_EQUITY, MonetaryAmount.euros("17.00"))),
                "Ajuste de la posición", "admin", when);
    }

    @Test
    @DisplayName("Un asiento manual y su anulación se recuperan con su motivo y su autor, sin cuenta de cliente")
    void aManualEntryAndItsReversalAreFoundWithReasonAndAuthor() {
        JournalEntry manual = aManualEntry(NOW);
        JournalEntry reversal = manual.reverse("Error al teclear", "otro-admin", NOW.plusSeconds(60));

        repository.save(manual);
        repository.save(reversal);

        assertThat(repository.findAll()).containsExactly(manual, reversal);
        JournalEntry foundManual = repository.findAll().get(0);
        assertThat(foundManual.source()).isEqualTo(new JournalSource(JournalSource.Kind.MANUAL, manual.id()));
        assertThat(foundManual.customerAccount()).isEmpty();
        assertThat(foundManual.reason()).contains("Ajuste de la posición");
        assertThat(foundManual.postedBy()).contains("admin");
        assertThat(foundManual.lines()).containsExactlyElementsOf(manual.lines());
        JournalEntry foundReversal = repository.findAll().get(1);
        assertThat(foundReversal.source()).isEqualTo(new JournalSource(JournalSource.Kind.REVERSAL, manual.id()));
        assertThat(foundReversal.reason()).contains("Error al teclear");
        assertThat(foundReversal.postedBy()).contains("otro-admin");
        assertThat(foundReversal.lines()).containsExactlyElementsOf(reversal.lines());
        assertThat(repository.existsFor(foundReversal.source())).isTrue();
    }

    @Test
    @DisplayName("findById devuelve el asiento con sus líneas, o vacío si no existe")
    void findByIdReturnsTheEntryOrNothing() {
        JournalEntry manual = aManualEntry(NOW);
        JournalEntry deposit = aDeposit("10.00", NOW);
        repository.save(manual);
        repository.save(deposit);

        assertThat(repository.findById(manual.id())).contains(manual);
        assertThat(repository.findById(manual.id()).orElseThrow().lines()).containsExactlyElementsOf(manual.lines());
        assertThat(repository.findById(deposit.id())).contains(deposit);
        assertThat(repository.findById(UUID.randomUUID())).isEmpty();
    }

    @Test
    @DisplayName("Una segunda anulación del mismo asiento se rechaza como ya anulado, aunque se guarde a la vez")
    void aSecondReversalOfTheSameEntryIsRejectedAsAlreadyReversed() {
        JournalEntry manual = aManualEntry(NOW);
        repository.save(manual);
        repository.save(manual.reverse("Primera", "admin", NOW.plusSeconds(1)));
        JournalEntry second = manual.reverse("Segunda", "admin", NOW.plusSeconds(2));

        assertThatExceptionOfType(EntryNotReversibleException.class).isThrownBy(() -> repository.save(second))
                .satisfies(error -> assertThat(error.messageCode()).isEqualTo("error.journal-entry.already-reversed"));
        assertThat(repository.findAll()).hasSize(2);
    }

    protected static JournalEntry aRevaluation(String rate, LocalDate rateDate) {
        return JournalEntry.forRevaluation(new Revaluation(Currency.getInstance("GBP"), new BigDecimal(rate), rateDate),
                new MonetaryAmount(new BigDecimal("100.00"), Currency.getInstance("GBP")),
                MonetaryAmount.euros("117.00"), NOW).orElseThrow();
    }

    @Test
    @DisplayName("Una revalorización guardada se recupera con su divisa, su tipo y la fecha del tipo")
    void aSavedRevaluationIsFoundWithItsRateAndDate() {
        JournalEntry revaluation = aRevaluation("1.19", LocalDate.of(2026, 12, 7));

        repository.save(revaluation);

        JournalEntry found = repository.findAll().get(0);
        assertThat(found).isEqualTo(revaluation);
        assertThat(found.source()).isEqualTo(revaluation.source());
        assertThat(found.customerAccount()).isEmpty();
        assertThat(found.revaluation()).contains(revaluation.revaluation().orElseThrow());
        assertThat(found.lines()).containsExactlyElementsOf(revaluation.lines());
        assertThat(repository.existsFor(revaluation.source())).isTrue();
    }

    @Test
    @DisplayName("Una segunda revalorización de la misma divisa y fecha se rechaza como ya revalorizada, aunque se guarde a la vez")
    void aSecondRevaluationOfTheSameCurrencyAndDateIsRejectedAsAlreadyRevalued() {
        repository.save(aRevaluation("1.19", LocalDate.of(2026, 12, 7)));
        JournalEntry second = aRevaluation("1.20", LocalDate.of(2026, 12, 7));

        assertThatExceptionOfType(AlreadyRevaluedException.class).isThrownBy(() -> repository.save(second));
        assertThat(repository.findAll()).hasSize(1);
        repository.save(aRevaluation("1.20", LocalDate.of(2026, 12, 8)));
        assertThat(repository.findAll()).hasSize(2);
    }

    @Test
    @DisplayName("Los argumentos son obligatorios")
    void theArgumentsAreRequired() {
        assertThatNullPointerException().isThrownBy(() -> repository.save(null));
        assertThatNullPointerException().isThrownBy(() -> repository.existsFor(null));
        assertThatNullPointerException().isThrownBy(() -> repository.findById(null));
    }
}
