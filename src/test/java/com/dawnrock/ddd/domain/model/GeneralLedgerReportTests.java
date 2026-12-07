package com.dawnrock.ddd.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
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
}
