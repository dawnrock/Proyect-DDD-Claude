package com.dawnrock.ddd.adapter.out.exchangerate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import java.time.LocalDate;
import java.util.Currency;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.dawnrock.ddd.domain.model.ExchangeRate;
import com.dawnrock.ddd.domain.model.ExchangeRateProvider;

class FakeExchangeRateProviderTests {

    private static final Currency EURO = Currency.getInstance("EUR");

    private final ExchangeRateProvider provider = new FakeExchangeRateProvider();

    @ParameterizedTest
    @CsvSource({"USD, 0.86", "GBP, 1.17", "CHF, 1.08"})
    @DisplayName("Las divisas de la tabla fija se cotizan a euros con su tipo y la fecha de la tabla")
    void theCurrenciesOfTheFixedTableAreQuotedInEurosWithTheirRateAndTheDateOfTheTable(String from, String rate) {
        ExchangeRate exchangeRate = provider.currentRate(Currency.getInstance(from), EURO).orElseThrow();

        assertThat(exchangeRate.from()).isEqualTo(Currency.getInstance(from));
        assertThat(exchangeRate.to()).isEqualTo(EURO);
        assertThat(exchangeRate.rate()).isEqualByComparingTo(rate);
        assertThat(exchangeRate.date()).isEqualTo(LocalDate.of(2026, 12, 4));
    }

    @ParameterizedTest
    @CsvSource({"JPY, EUR", "EUR, USD", "USD, GBP", "EUR, EUR"})
    @DisplayName("Un par que la tabla no tiene no se publica")
    void aPairTheTableDoesNotHaveIsNotPublished(String from, String to) {
        assertThat(provider.currentRate(Currency.getInstance(from), Currency.getInstance(to))).isEmpty();
    }

    @Test
    @DisplayName("Las divisas son obligatorias")
    void theCurrenciesAreRequired() {
        assertThatNullPointerException().isThrownBy(() -> provider.currentRate(null, EURO));
        assertThatNullPointerException().isThrownBy(() -> provider.currentRate(EURO, null));
    }
}
