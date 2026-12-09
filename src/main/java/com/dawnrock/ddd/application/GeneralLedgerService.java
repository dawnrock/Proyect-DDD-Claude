package com.dawnrock.ddd.application;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import lombok.extern.slf4j.Slf4j;

import com.dawnrock.ddd.domain.model.CheckingAccountRepository;
import com.dawnrock.ddd.domain.model.CurrencyExchanged;
import com.dawnrock.ddd.domain.model.EntryNotReversibleException;
import com.dawnrock.ddd.domain.model.GeneralLedgerReport;
import com.dawnrock.ddd.domain.model.JournalEntry;
import com.dawnrock.ddd.domain.model.JournalEntryRepository;
import com.dawnrock.ddd.domain.model.JournalLine;
import com.dawnrock.ddd.domain.model.JournalSource;
import com.dawnrock.ddd.domain.model.LedgerAccount;
import com.dawnrock.ddd.domain.model.MoneyDeposited;
import com.dawnrock.ddd.domain.model.MoneyWithdrawn;

/**
 * Casos de uso del libro mayor (#259): asentar los ingresos, las retiradas y los cambios de divisa, y consultarlo; y, para
 * el administrador, asentar y anular asientos manuales (#260). Las reglas (R38 a R40, R42 a R44) siguen en
 * {@link JournalEntry} y {@link GeneralLedgerReport}; el servicio carga, llama y guarda. Contratos:
 * {@code docs/contracts/general-ledger.md} y {@code docs/contracts/manual-journal-entries.md}. Sin anotaciones de Spring: lo construye {@code config}.
 *
 * <p>Los asientos nacen de los eventos que entrega el outbox (ADR 0021, ADR 0033), al menos una vez: asentar un suceso
 * ya asentado no hace nada. {@code book} corre en la transacción del relé del outbox (la de la entrega del evento); la
 * consulta, en una unidad de trabajo.
 */
@Slf4j
public class GeneralLedgerService implements GeneralLedgerQueries, GeneralLedgerCommands {

    private final JournalEntryRepository journal;
    private final CheckingAccountRepository accounts;
    private final UnitOfWork unitOfWork;
    private final Clock clock;

    /**
     * Recibe sus colaboradores ya construidos: los entrega {@code config.GeneralLedgerConfiguration}.
     *
     * @param journal    repositorio de asientos
     * @param accounts   repositorio de cuentas, para sumar sus saldos
     * @param unitOfWork unidad de trabajo de las consultas y de los asientos manuales
     * @param clock      reloj del sistema, para la fecha de los asientos manuales
     */
    public GeneralLedgerService(JournalEntryRepository journal, CheckingAccountRepository accounts,
                                UnitOfWork unitOfWork, Clock clock) {
        this.journal = journal;
        this.accounts = accounts;
        this.unitOfWork = unitOfWork;
        this.clock = clock;
    }

    /**
     * Asienta un ingreso (R42), salvo que ya esté asentado.
     *
     * @param event ingreso de un cliente que se asienta
     */
    public void book(MoneyDeposited event) {
        bookOnce(JournalEntry.forDeposit(event));
    }

    /**
     * Asienta una retirada aprobada (R42), salvo que ya esté asentada.
     *
     * @param event retirada aprobada que se asienta
     */
    public void book(MoneyWithdrawn event) {
        bookOnce(JournalEntry.forWithdrawal(event));
    }

    /**
     * Asienta un cambio de divisa (R39), salvo que ya esté asentado.
     *
     * @param event cambio de divisa que se asienta
     */
    public void book(CurrencyExchanged event) {
        bookOnce(JournalEntry.forCurrencyExchange(event));
    }

    private void bookOnce(JournalEntry entry) {
        if (!journal.existsFor(entry.source())) {
            journal.save(entry);
        }
    }

    @Override
    public GeneralLedgerSummary summary(Caller caller) {
        if (!caller.admin()) {
            throw ForbiddenOperationException.viewGeneralLedger();
        }
        return unitOfWork.execute(() -> {
            GeneralLedgerReport report = GeneralLedgerReport.of(journal.findAll());
            BigDecimal accountBalances = accounts.findAll().stream()
                    .map(account -> account.currentBalance().amount())
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            return toSummary(report, accountBalances);
        });
    }

    @Override
    public List<ManualEntrySummary> manualEntries(Caller caller) {
        if (!caller.admin()) {
            throw ForbiddenOperationException.viewGeneralLedger();
        }
        return unitOfWork.execute(() -> {
            List<JournalEntry> all = journal.findAll();
            Map<UUID, UUID> reversalOf = all.stream()
                    .filter(entry -> entry.source().kind() == JournalSource.Kind.REVERSAL)
                    .collect(Collectors.toMap(entry -> entry.source().id(), JournalEntry::id));
            return all.stream()
                    .filter(entry -> entry.source().kind().isPostedByAdministrator())
                    .sorted(Comparator.comparing(JournalEntry::bookedAt).thenComparing(JournalEntry::id).reversed())
                    .map(entry -> ManualEntryViews.toSummary(entry, Optional.ofNullable(reversalOf.get(entry.id()))))
                    .toList();
        });
    }

    @Override
    public ManualEntrySummary post(Caller caller, PostManualEntryCommand command) {
        requireToPostEntries(caller);
        JournalEntry entry = unitOfWork.execute(() -> journal.save(JournalEntry.postManual(
                command.lines().stream().map(ManualEntryViews::toLine).toList(), command.reason(),
                caller.username(), clock.instant())));
        audit(entry);
        return ManualEntryViews.toSummary(entry, Optional.empty());
    }

    @Override
    public ManualEntrySummary reverse(Caller caller, ReverseEntryCommand command) {
        requireToPostEntries(caller);
        JournalEntry reversal = unitOfWork.execute(() -> {
            JournalEntry original = journal.findById(command.entryId())
                    .orElseThrow(() -> new JournalEntryNotFoundException(command.entryId()));
            // Si dos anulaciones llegan a la vez, la que pierde falla al guardar con la misma excepción (el índice único)
            if (journal.existsFor(new JournalSource(JournalSource.Kind.REVERSAL, original.id()))) {
                throw EntryNotReversibleException.alreadyReversed(original.id());
            }
            return journal.save(original.reverse(command.reason(), caller.username(), clock.instant()));
        });
        audit(reversal);
        return ManualEntryViews.toSummary(reversal, Optional.empty());
    }

    private static void requireToPostEntries(Caller caller) {
        if (!caller.admin()) {
            throw ForbiddenOperationException.postJournalEntries();
        }
    }

    /**
     * La línea de auditoría de un asiento manual o una anulación: quién, qué y por cuánto. El motivo no va al log (es
     * texto libre del usuario): queda en el asiento, que es el registro de auditoría.
     */
    private static void audit(JournalEntry entry) {
        log.info("Auditoría · asiento {} {} · por {} · {} líneas · {}", entry.source().kind(), entry.id(),
                entry.postedBy().orElse("?"), entry.lines().size(), entry.debits());
    }

    private static GeneralLedgerSummary toSummary(GeneralLedgerReport report, BigDecimal accountBalances) {
        List<CurrencyLedgerTotals> currencies = report.currencies().stream()
                .map(row -> new CurrencyLedgerTotals(row.currency().getCurrencyCode(), row.amountIn().amount(),
                        row.amountOut().amount(), row.ledgerValue().amount(), row.marginEarned().amount(),
                        row.operations(), row.revaluation().amount(),
                        row.lastRevaluationRate().map(RateViews::plain), row.lastRevaluationDate()))
                .toList();
        LedgerTotals total = new LedgerTotals(report.debits().amount(), report.credits().amount(),
                report.balance(LedgerAccount.CASH).amount(),
                report.balance(LedgerAccount.FOREIGN_CURRENCY_POSITION).amount(),
                report.balance(LedgerAccount.CUSTOMER_DEPOSITS).amount(), accountBalances,
                report.balance(LedgerAccount.FX_INCOME).amount(),
                report.balance(LedgerAccount.OPERATING_EXPENSES).amount(), report.balance(LedgerAccount.BANK_EQUITY).amount(),
                report.balance(LedgerAccount.UNREALIZED_FX_GAINS).amount(),
                report.balance(LedgerAccount.UNREALIZED_FX_LOSSES).amount(), report.entries());
        return new GeneralLedgerSummary(JournalLine.LEDGER_CURRENCY.getCurrencyCode(), currencies, total);
    }
}
