package com.dawnrock.ddd.application;

import java.math.BigDecimal;
import java.util.List;

import com.dawnrock.ddd.domain.model.CheckingAccountRepository;
import com.dawnrock.ddd.domain.model.CurrencyExchanged;
import com.dawnrock.ddd.domain.model.GeneralLedgerReport;
import com.dawnrock.ddd.domain.model.JournalEntry;
import com.dawnrock.ddd.domain.model.JournalEntryRepository;
import com.dawnrock.ddd.domain.model.JournalLine;
import com.dawnrock.ddd.domain.model.LedgerAccount;
import com.dawnrock.ddd.domain.model.MoneyDeposited;
import com.dawnrock.ddd.domain.model.MoneyWithdrawn;

/**
 * Casos de uso del libro mayor (#259): asentar los ingresos, las retiradas y los cambios de divisa, y consultarlo. Las
 * reglas (R38 a R40, R42) siguen en {@link JournalEntry} y {@link GeneralLedgerReport}; el servicio carga, llama y
 * guarda. Contrato: {@code docs/contracts/general-ledger.md}. Sin anotaciones de Spring: lo construye {@code config}.
 *
 * <p>Los asientos nacen de los eventos que entrega el outbox (ADR 0021, ADR 0033), al menos una vez: asentar un suceso
 * ya asentado no hace nada. {@code book} corre en la transacción del relé del outbox (la de la entrega del evento); la
 * consulta, en una unidad de trabajo.
 */
public class GeneralLedgerService implements GeneralLedgerQueries, GeneralLedgerCommands {

    private final JournalEntryRepository journal;
    private final CheckingAccountRepository accounts;
    private final UnitOfWork unitOfWork;

    /** Recibe sus colaboradores ya construidos: los entrega {@code config.GeneralLedgerConfiguration}. */
    public GeneralLedgerService(JournalEntryRepository journal, CheckingAccountRepository accounts,
                                UnitOfWork unitOfWork) {
        this.journal = journal;
        this.accounts = accounts;
        this.unitOfWork = unitOfWork;
    }

    /** Asienta un ingreso (R42), salvo que ya esté asentado. */
    public void book(MoneyDeposited event) {
        bookOnce(JournalEntry.forDeposit(event));
    }

    /** Asienta una retirada aprobada (R42), salvo que ya esté asentada. */
    public void book(MoneyWithdrawn event) {
        bookOnce(JournalEntry.forWithdrawal(event));
    }

    /** Asienta un cambio de divisa (R39), salvo que ya esté asentado. */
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
        throw new UnsupportedOperationException("pendiente: backend-dev");
    }

    @Override
    public ManualEntrySummary post(Caller caller, PostManualEntryCommand command) {
        throw new UnsupportedOperationException("pendiente: backend-dev");
    }

    @Override
    public ManualEntrySummary reverse(Caller caller, ReverseEntryCommand command) {
        throw new UnsupportedOperationException("pendiente: backend-dev");
    }

    private static GeneralLedgerSummary toSummary(GeneralLedgerReport report, BigDecimal accountBalances) {
        List<CurrencyLedgerTotals> currencies = report.currencies().stream()
                .map(row -> new CurrencyLedgerTotals(row.currency().getCurrencyCode(), row.amountIn().amount(),
                        row.amountOut().amount(), row.ledgerValue().amount(), row.marginEarned().amount(),
                        row.operations()))
                .toList();
        LedgerTotals total = new LedgerTotals(report.debits().amount(), report.credits().amount(),
                report.balance(LedgerAccount.CASH).amount(),
                report.balance(LedgerAccount.FOREIGN_CURRENCY_POSITION).amount(),
                report.balance(LedgerAccount.CUSTOMER_DEPOSITS).amount(), accountBalances,
                report.balance(LedgerAccount.FX_INCOME).amount(),
                BigDecimal.ZERO, BigDecimal.ZERO, // pendiente: backend-dev (T4, T6), gastos y fondos propios
                report.entries());
        return new GeneralLedgerSummary(JournalLine.LEDGER_CURRENCY.getCurrencyCode(), currencies, total);
    }
}
