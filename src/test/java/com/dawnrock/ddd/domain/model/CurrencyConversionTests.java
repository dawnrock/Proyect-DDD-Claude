package com.dawnrock.ddd.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import java.math.BigDecimal;
import java.util.Currency;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class CurrencyConversionTests {

    private static final Currency POUND = Currency.getInstance("GBP");
    private static final MonetaryAmount HUNDRED_POUNDS = new MonetaryAmount(new BigDecimal("100.00"), POUND);

    @Test
    @DisplayName("Un cambio guarda el importe original, el tipo aplicado y el importe convertido")
    void aConversionKeepsTheOriginalAmountTheAppliedRateAndTheConvertedAmount() {
        CurrencyConversion conversion = new CurrencyConversion(HUNDRED_POUNDS, new BigDecimal("1.16415"),
                MonetaryAmount.euros("116.42"));

        assertThat(conversion.original()).isEqualTo(HUNDRED_POUNDS);
        assertThat(conversion.appliedRate()).isEqualByComparingTo("1.16415");
        assertThat(conversion.converted()).isEqualTo(MonetaryAmount.euros("116.42"));
    }

    @Test
    @DisplayName("El importe convertido debe ser el original por el tipo aplicado (R37)")
    void theConvertedAmountMustBeTheOriginalTimesTheAppliedRate() {
        assertThatExceptionOfType(IllegalArgumentException.class).isThrownBy(() -> new CurrencyConversion(
                HUNDRED_POUNDS, new BigDecimal("1.16415"), MonetaryAmount.euros("200.00")));
    }

    @Test
    @DisplayName("El cambio es entre dos divisas distintas y con un tipo positivo (R33)")
    void theConversionIsBetweenTwoDifferentCurrenciesWithAPositiveRate() {
        assertThatExceptionOfType(IllegalArgumentException.class).isThrownBy(() -> new CurrencyConversion(
                MonetaryAmount.euros("100.00"), BigDecimal.ONE, MonetaryAmount.euros("100.00")));
        assertThatExceptionOfType(IllegalArgumentException.class).isThrownBy(() -> new CurrencyConversion(
                HUNDRED_POUNDS, BigDecimal.ZERO, MonetaryAmount.euros("0.00")));
    }

    @Test
    @DisplayName("Los importes de un cambio son obligatorios")
    void theAmountsOfAConversionAreRequired() {
        assertThatNullPointerException().isThrownBy(
                () -> new CurrencyConversion(null, BigDecimal.ONE, MonetaryAmount.euros("1.00")));
        assertThatNullPointerException().isThrownBy(
                () -> new CurrencyConversion(HUNDRED_POUNDS, null, MonetaryAmount.euros("1.00")));
        assertThatNullPointerException().isThrownBy(
                () -> new CurrencyConversion(HUNDRED_POUNDS, BigDecimal.ONE, null));
    }
}
