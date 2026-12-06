package com.dawnrock.ddd.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Currency;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ExchangeRateTests {

    private static final Currency EURO = Currency.getInstance("EUR");
    private static final Currency POUND = Currency.getInstance("GBP");
    private static final Currency DOLLAR = Currency.getInstance("USD");
    private static final LocalDate DATE = LocalDate.of(2026, 12, 4);

    @ParameterizedTest
    @CsvSource({"0", "-1.17"})
    @DisplayName("Un tipo de cambio no puede ser cero ni negativo (R33)")
    void anExchangeRateCannotBeZeroOrNegative(String rate) {
        assertThatExceptionOfType(IllegalArgumentException.class)
                .isThrownBy(() -> new ExchangeRate(POUND, EURO, new BigDecimal(rate), DATE));
    }

    @Test
    @DisplayName("Un tipo de cambio guarda como mucho 12 decimales, redondeados con HALF_EVEN")
    void anExchangeRateKeepsAtMostTwelveDecimals() {
        ExchangeRate rate = new ExchangeRate(POUND, EURO, new BigDecimal("1.1712345678905"), DATE);

        assertThat(rate.rate()).isEqualByComparingTo("1.171234567890");
        assertThat(rate.rate().scale()).isEqualTo(12);
        assertThat(new ExchangeRate(POUND, EURO, new BigDecimal("1.17"), DATE).rate()).isEqualTo(new BigDecimal("1.17"));
    }

    @Test
    @DisplayName("Un tipo de cambio es entre dos divisas distintas (R33)")
    void anExchangeRateIsBetweenTwoDifferentCurrencies() {
        assertThatExceptionOfType(IllegalArgumentException.class)
                .isThrownBy(() -> new ExchangeRate(EURO, EURO, BigDecimal.ONE, DATE));
    }

    @Test
    @DisplayName("Un tipo de cambio exige todos sus datos")
    void anExchangeRateRequiresAllItsData() {
        assertThatNullPointerException().isThrownBy(() -> new ExchangeRate(null, EURO, BigDecimal.ONE, DATE));
        assertThatNullPointerException().isThrownBy(() -> new ExchangeRate(POUND, null, BigDecimal.ONE, DATE));
        assertThatNullPointerException().isThrownBy(() -> new ExchangeRate(POUND, EURO, null, DATE));
        assertThatNullPointerException().isThrownBy(() -> new ExchangeRate(POUND, EURO, BigDecimal.ONE, null));
    }

    @ParameterizedTest
    @CsvSource({
            "GBP, 1.17, 100.00, 117.00",
            "GBP, 1.16415, 100.00, 116.42",
            "GBP, 1.16415, 0.01, 0.01",
            "USD, 0.86, 33.33, 28.66",
            "USD, 0.85555, 10.00, 8.56"})
    @DisplayName("Convertir redondea a los decimales de la divisa de destino con HALF_UP")
    void convertingRoundsToTheTargetCurrencyDigitsHalfUp(String from, String rate, String amount, String expected) {
        Currency source = Currency.getInstance(from);
        ExchangeRate exchangeRate = new ExchangeRate(source, EURO, new BigDecimal(rate), DATE);

        MonetaryAmount converted = exchangeRate.convert(new MonetaryAmount(new BigDecimal(amount), source));

        assertThat(converted).isEqualTo(new MonetaryAmount(new BigDecimal(expected), EURO));
    }

    @Test
    @DisplayName("Convertir a una divisa sin decimales redondea a unidades enteras")
    void convertingToACurrencyWithoutDecimalsRoundsToWholeUnits() {
        Currency yen = Currency.getInstance("JPY");
        ExchangeRate exchangeRate = new ExchangeRate(EURO, yen, new BigDecimal("162.5"), DATE);

        assertThat(exchangeRate.convert(MonetaryAmount.euros("10.01")).amount()).isEqualTo(new BigDecimal("1627"));
    }

    @Test
    @DisplayName("Un tipo de cambio solo convierte importes de su divisa de origen (R33)")
    void anExchangeRateOnlyConvertsAmountsInItsSourceCurrency() {
        ExchangeRate exchangeRate = new ExchangeRate(POUND, EURO, new BigDecimal("1.17"), DATE);
        MonetaryAmount dollars = new MonetaryAmount(new BigDecimal("100.00"), DOLLAR);

        assertThatExceptionOfType(CurrencyMismatchException.class).isThrownBy(() -> exchangeRate.convert(dollars));
    }
}
