package com.dawnrock.ddd.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Currency;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class GeneralLedgerReportTests {

    private static final Currency POUND = Currency.getInstance("GBP");
    private static final Currency DOLLAR = Currency.getInstance("USD");
    private static final Instant NOW = Instant.parse("2026-12-06T10:00:00Z");

    private static JournalEntry deposit(String amount) {
        return JournalEntry.forDeposit(
                new MoneyDeposited(UUID.randomUUID(), UUID.randomUUID(), MonetaryAmount.euros(amount), NOW));
    }

    private static JournalEntry withdrawal(String amount) {
        return JournalEntry.forWithdrawal(
                new MoneyWithdrawn(UUID.randomUUID(), UUID.randomUUID(), MonetaryAmount.euros(amount), NOW));
    }

    private static JournalEntry exchange(Currency currency, String original, String marketValue, String converted,
                                         String margin) {
        return JournalEntry.forCurrencyExchange(new CurrencyExchanged(UUID.randomUUID(), UUID.randomUUID(),
                new MonetaryAmount(new BigDecimal(original), currency), new BigDecimal("1.17"),
                new BigDecimal("1.16415000"), MonetaryAmount.euros(marketValue), MonetaryAmount.euros(converted),
                MonetaryAmount.euros(margin), NOW));
    }

    @Test
    @DisplayName("Sin asientos el informe está vacío y todos los totales son cero")
    void withoutEntriesTheReportIsEmptyWithZeroTotals() {
        GeneralLedgerReport report = GeneralLedgerReport.of(List.of());

        assertThat(report.currencies()).isEmpty();
        assertThat(report.entries()).isZero();
        assertThat(report.debits()).isEqualTo(MonetaryAmount.euros("0.00"));
        assertThat(report.credits()).isEqualTo(MonetaryAmount.euros("0.00"));
        for (LedgerAccount account : LedgerAccount.values()) {
            assertThat(report.balance(account)).isEqualTo(MonetaryAmount.euros("0.00"));
        }
    }

    @Test
    @DisplayName("Ingresos, una retirada y tres cambios dan tres filas, el debe igual al haber y los saldos correctos")
    void depositsAWithdrawalAndExchangesGiveThreeRowsAndBalancedTotals() {
        List<JournalEntry> entries = new ArrayList<>(List.of(
                deposit("200.00"), deposit("50.00"), withdrawal("30.00"),
                exchange(POUND, "100.00", "117.00", "116.42", "0.58"),
                exchange(POUND, "10.00", "11.70", "11.64", "0.06"),
                exchange(DOLLAR, "100.00", "86.00", "85.57", "0.43")));

        GeneralLedgerReport report = GeneralLedgerReport.of(entries);

        assertThat(report.currencies()).extracting(row -> row.currency().getCurrencyCode())
                .containsExactly("EUR", "GBP", "USD");
        GeneralLedgerReport.CurrencyTotals euro = report.currencies().get(0);
        assertThat(euro.amountIn()).isEqualTo(MonetaryAmount.euros("250.00"));
        assertThat(euro.amountOut()).isEqualTo(MonetaryAmount.euros("30.00"));
        assertThat(euro.ledgerValue()).isEqualTo(MonetaryAmount.euros("220.00"));
        assertThat(euro.marginEarned()).isEqualTo(MonetaryAmount.euros("0.00"));
        assertThat(euro.operations()).isEqualTo(3);
        GeneralLedgerReport.CurrencyTotals pounds = report.currencies().get(1);
        assertThat(pounds.amountIn()).isEqualTo(new MonetaryAmount(new BigDecimal("110.00"), POUND));
        assertThat(pounds.amountOut()).isEqualTo(MonetaryAmount.zero(POUND));
        assertThat(pounds.ledgerValue()).isEqualTo(MonetaryAmount.euros("128.70"));
        assertThat(pounds.marginEarned()).isEqualTo(MonetaryAmount.euros("0.64"));
        assertThat(pounds.operations()).isEqualTo(2);
        GeneralLedgerReport.CurrencyTotals dollars = report.currencies().get(2);
        assertThat(dollars.ledgerValue()).isEqualTo(MonetaryAmount.euros("86.00"));
        assertThat(dollars.marginEarned()).isEqualTo(MonetaryAmount.euros("0.43"));
        assertThat(dollars.operations()).isEqualTo(1);

        assertThat(report.entries()).isEqualTo(6);
        assertThat(report.debits()).isEqualTo(report.credits());
        assertThat(report.balance(LedgerAccount.CASH)).isEqualTo(MonetaryAmount.euros("6.37"));
        assertThat(report.balance(LedgerAccount.FOREIGN_CURRENCY_POSITION)).isEqualTo(MonetaryAmount.euros("214.70"));
        assertThat(report.balance(LedgerAccount.CUSTOMER_DEPOSITS)).isEqualTo(MonetaryAmount.euros("220.00"));
        assertThat(report.balance(LedgerAccount.FX_INCOME)).isEqualTo(MonetaryAmount.euros("1.07"));
    }

    private static JournalEntry manual(String reason, JournalLine... lines) {
        return JournalEntry.postManual(List.of(lines), reason, "admin", NOW);
    }

    private static JournalEntry cashDifference(String amount) {
        return manual("Diferencia de caja", JournalLine.debit(LedgerAccount.OPERATING_EXPENSES,
                MonetaryAmount.euros(amount)), JournalLine.credit(LedgerAccount.CASH, MonetaryAmount.euros(amount)));
    }

    private static MonetaryAmount pounds(String amount) {
        return new MonetaryAmount(new BigDecimal(amount), POUND);
    }

    @Test
    @DisplayName("Un gasto manual de 10 € contra caja sube los gastos de explotación y baja la caja, y su anulación lo deja como estaba")
    void aManualExpenseAgainstCashAndItsReversalLeaveEveryBalanceAsBefore() {
        List<JournalEntry> before = List.of(deposit("200.00"), exchange(POUND, "100.00", "117.00", "116.42", "0.58"));
        JournalEntry difference = cashDifference("10.00");
        GeneralLedgerReport baseline = GeneralLedgerReport.of(before);

        GeneralLedgerReport withDifference = GeneralLedgerReport.of(append(before, difference));
        GeneralLedgerReport withReversal = GeneralLedgerReport
                .of(append(before, difference, difference.reverse("Error", "admin", NOW)));

        assertThat(withDifference.balance(LedgerAccount.OPERATING_EXPENSES)).isEqualTo(MonetaryAmount.euros("10.00"));
        assertThat(withDifference.balance(LedgerAccount.CASH))
                .isEqualTo(baseline.balance(LedgerAccount.CASH).subtract(MonetaryAmount.euros("10.00")));
        for (LedgerAccount account : LedgerAccount.values()) {
            assertThat(withReversal.balance(account)).isEqualTo(baseline.balance(account));
        }
        assertThat(withReversal.debits()).isEqualTo(withReversal.credits());
        assertThat(withReversal.debits()).isEqualTo(baseline.debits().add(MonetaryAmount.euros("20.00")));
        assertThat(withReversal.entries()).isEqualTo(baseline.entries() + 2);
    }

    @Test
    @DisplayName("Una aportación de capital sube los fondos propios, que aumentan con el haber")
    void aCapitalContributionRaisesBankEquity() {
        JournalEntry contribution = manual("Aportación de capital", JournalLine.debit(LedgerAccount.CASH,
                MonetaryAmount.euros("1000.00")), JournalLine.credit(LedgerAccount.BANK_EQUITY,
                MonetaryAmount.euros("1000.00")));

        GeneralLedgerReport report = GeneralLedgerReport.of(List.of(contribution));

        assertThat(report.balance(LedgerAccount.BANK_EQUITY)).isEqualTo(MonetaryAmount.euros("1000.00"));
        assertThat(report.balance(LedgerAccount.CASH)).isEqualTo(MonetaryAmount.euros("1000.00"));
        assertThat(report.balance(LedgerAccount.CUSTOMER_DEPOSITS)).isEqualTo(MonetaryAmount.euros("0.00"));
    }

    @Test
    @DisplayName("Un asiento manual sin posición en divisa cuenta como una operación de la fila del euro, sin mover sus importes")
    void aManualEntryWithoutAPositionCountsInTheLedgerCurrencyRow() {
        GeneralLedgerReport report = GeneralLedgerReport.of(List.of(deposit("50.00"), cashDifference("10.00")));

        GeneralLedgerReport.CurrencyTotals euro = report.currencies().get(0);
        assertThat(report.currencies()).hasSize(1);
        assertThat(euro.operations()).isEqualTo(2);
        assertThat(euro.amountIn()).isEqualTo(MonetaryAmount.euros("50.00"));
        assertThat(euro.amountOut()).isEqualTo(MonetaryAmount.euros("0.00"));
        assertThat(euro.ledgerValue()).isEqualTo(MonetaryAmount.euros("50.00"));
    }

    @Test
    @DisplayName("Un asiento manual sin otros asientos crea la fila del euro con una operación")
    void aManualEntryAloneCreatesTheLedgerCurrencyRow() {
        GeneralLedgerReport report = GeneralLedgerReport.of(List.of(cashDifference("10.00")));

        assertThat(report.currencies()).singleElement().satisfies(row -> {
            assertThat(row.currency().getCurrencyCode()).isEqualTo("EUR");
            assertThat(row.operations()).isEqualTo(1);
        });
    }

    @Test
    @DisplayName("Una línea manual en la posición cuenta en la fila de su divisa: el debe entra, el haber sale, y se anula")
    void aManualPositionLineCountsInItsCurrencyRow() {
        JournalEntry adjustment = manual("Ajuste de la posición",
                JournalLine.debit(LedgerAccount.FOREIGN_CURRENCY_POSITION, MonetaryAmount.euros("117.00"),
                        pounds("100.00")),
                JournalLine.credit(LedgerAccount.BANK_EQUITY, MonetaryAmount.euros("117.00")));

        GeneralLedgerReport once = GeneralLedgerReport.of(List.of(adjustment));
        GeneralLedgerReport reversed = GeneralLedgerReport
                .of(List.of(adjustment, adjustment.reverse("Error", "admin", NOW)));

        assertThat(once.currencies()).hasSize(1);
        GeneralLedgerReport.CurrencyTotals row = once.currencies().get(0);
        assertThat(row.currency()).isEqualTo(POUND);
        assertThat(row.amountIn()).isEqualTo(pounds("100.00"));
        assertThat(row.amountOut()).isEqualTo(pounds("0.00"));
        assertThat(row.ledgerValue()).isEqualTo(MonetaryAmount.euros("117.00"));
        assertThat(row.marginEarned()).isEqualTo(MonetaryAmount.euros("0.00"));
        assertThat(row.operations()).isEqualTo(1);
        assertThat(once.balance(LedgerAccount.FOREIGN_CURRENCY_POSITION)).isEqualTo(MonetaryAmount.euros("117.00"));
        GeneralLedgerReport.CurrencyTotals cancelled = reversed.currencies().get(0);
        assertThat(cancelled.amountIn()).isEqualTo(pounds("100.00"));
        assertThat(cancelled.amountOut()).isEqualTo(pounds("100.00"));
        assertThat(cancelled.ledgerValue()).isEqualTo(MonetaryAmount.euros("0.00"));
        assertThat(cancelled.operations()).isEqualTo(2);
        assertThat(reversed.balance(LedgerAccount.FOREIGN_CURRENCY_POSITION)).isEqualTo(MonetaryAmount.euros("0.00"));
    }

    @Test
    @DisplayName("Con posiciones en dos divisas, cada una mueve su fila y la operación cuenta en la de la primera línea")
    void withPositionsInTwoCurrenciesTheOperationCountsInTheFirstOnes() {
        JournalEntry transfer = manual("Traspaso entre divisas",
                JournalLine.debit(LedgerAccount.FOREIGN_CURRENCY_POSITION, MonetaryAmount.euros("86.00"),
                        new MonetaryAmount(new BigDecimal("100.00"), DOLLAR)),
                JournalLine.credit(LedgerAccount.FOREIGN_CURRENCY_POSITION, MonetaryAmount.euros("86.00"),
                        pounds("73.50")));

        GeneralLedgerReport report = GeneralLedgerReport.of(List.of(transfer));

        assertThat(report.currencies()).extracting(row -> row.currency().getCurrencyCode())
                .containsExactly("GBP", "USD");
        GeneralLedgerReport.CurrencyTotals gbp = report.currencies().get(0);
        GeneralLedgerReport.CurrencyTotals usd = report.currencies().get(1);
        assertThat(gbp.amountOut()).isEqualTo(pounds("73.50"));
        assertThat(gbp.ledgerValue()).isEqualTo(MonetaryAmount.euros("-86.00"));
        assertThat(gbp.operations()).isZero();
        assertThat(usd.amountIn()).isEqualTo(new MonetaryAmount(new BigDecimal("100.00"), DOLLAR));
        assertThat(usd.ledgerValue()).isEqualTo(MonetaryAmount.euros("86.00"));
        assertThat(usd.operations()).isEqualTo(1);
        assertThat(report.entries()).isEqualTo(1);
    }

    private static JournalEntry revaluation(String rate, LocalDate date, String foreignBalance, String bookedValue) {
        return JournalEntry.forRevaluation(new Revaluation(POUND, new BigDecimal(rate), date), pounds(foreignBalance),
                MonetaryAmount.euros(bookedValue), NOW).orElseThrow();
    }

    @Test
    @DisplayName("Un cambio, una revalorización con ganancia y otra con pérdida dejan el valor, lo acumulado, el último tipo y los saldos correctos")
    void anExchangeAGainAndALossRevaluationLeaveTheRowAndTheBalancesRight() {
        List<JournalEntry> entries = List.of(deposit("200.00"),
                exchange(POUND, "100.00", "117.00", "116.42", "0.58"),
                revaluation("1.19", LocalDate.of(2026, 12, 7), "100.00", "117.00"),
                revaluation("1.15", LocalDate.of(2026, 12, 8), "100.00", "119.00"));

        GeneralLedgerReport report = GeneralLedgerReport.of(entries);

        GeneralLedgerReport.CurrencyTotals row = report.currencies().get(1);
        assertThat(row.currency()).isEqualTo(POUND);
        assertThat(row.amountIn()).isEqualTo(pounds("100.00"));
        assertThat(row.amountOut()).isEqualTo(MonetaryAmount.zero(POUND));
        assertThat(row.ledgerValue()).isEqualTo(MonetaryAmount.euros("115.00"));
        assertThat(row.revaluation()).isEqualTo(MonetaryAmount.euros("-2.00"));
        assertThat(row.lastRevaluationRate()).hasValueSatisfying(rate -> assertThat(rate).isEqualByComparingTo("1.15"));
        assertThat(row.lastRevaluationDate()).contains(LocalDate.of(2026, 12, 8));
        assertThat(row.foreignBalance()).isEqualTo(pounds("100.00"));
        assertThat(row.operations()).isEqualTo(3);
        assertThat(report.balance(LedgerAccount.FOREIGN_CURRENCY_POSITION)).isEqualTo(MonetaryAmount.euros("115.00"));
        assertThat(report.balance(LedgerAccount.UNREALIZED_FX_GAINS)).isEqualTo(MonetaryAmount.euros("2.00"));
        assertThat(report.balance(LedgerAccount.UNREALIZED_FX_LOSSES)).isEqualTo(MonetaryAmount.euros("4.00"));
        assertThat(report.debits()).isEqualTo(report.credits());
        assertThat(report.entries()).isEqualTo(4);
        assertThat(report.currencies().stream().mapToLong(GeneralLedgerReport.CurrencyTotals::operations).sum())
                .isEqualTo(report.entries());
    }

    @Test
    @DisplayName("El último tipo es el de la fecha más reciente aunque los asientos lleguen en otro orden")
    void theLastRateIsTheOneOfTheLatestDate() {
        GeneralLedgerReport report = GeneralLedgerReport.of(List.of(
                exchange(POUND, "100.00", "117.00", "116.42", "0.58"),
                revaluation("1.15", LocalDate.of(2026, 12, 8), "100.00", "117.00"),
                revaluation("1.19", LocalDate.of(2026, 12, 7), "100.00", "115.00")));

        assertThat(report.currencies().get(0).lastRevaluationDate()).contains(LocalDate.of(2026, 12, 8));
    }

    @Test
    @DisplayName("Una divisa sin revalorizar no tiene revalorización acumulada ni último tipo, ni la del euro")
    void aCurrencyNeverRevaluedHasNoRevaluation() {
        GeneralLedgerReport report = GeneralLedgerReport.of(List.of(deposit("10.00"),
                exchange(POUND, "100.00", "117.00", "116.42", "0.58")));

        assertThat(report.currencies()).allSatisfy(row -> {
            assertThat(row.revaluation()).isEqualTo(MonetaryAmount.euros("0.00"));
            assertThat(row.lastRevaluationRate()).isEmpty();
            assertThat(row.lastRevaluationDate()).isEmpty();
        });
    }

    private static List<JournalEntry> append(List<JournalEntry> entries, JournalEntry... more) {
        List<JournalEntry> all = new ArrayList<>(entries);
        all.addAll(List.of(more));
        return all;
    }
}
