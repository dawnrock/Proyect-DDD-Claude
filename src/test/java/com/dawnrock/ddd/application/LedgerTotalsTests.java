package com.dawnrock.ddd.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class LedgerTotalsTests {

    private static LedgerTotals withDepositsAndBalances(String customerDeposits, String accountBalances) {
        BigDecimal zero = BigDecimal.ZERO;
        return new LedgerTotals(zero, zero, zero, zero, new BigDecimal(customerDeposits),
                new BigDecimal(accountBalances), zero, zero, zero, 0);
    }

    @ParameterizedTest(name = "depósitos {0}, saldos {1} → {2}")
    @CsvSource({"166.42, 166.42, true", "166.4, 166.40, true", "166.42, 216.42, false", "0.00, 0, true"})
    @DisplayName("Cuadra solo si los depósitos de clientes igualan la suma de los saldos, sin mirar los decimales (R42)")
    void itIsReconciledOnlyWhenCustomerDepositsEqualTheAccountBalances(String deposits, String balances,
                                                                         boolean reconciled) {
        assertThat(withDepositsAndBalances(deposits, balances).reconciled()).isEqualTo(reconciled);
    }
}
