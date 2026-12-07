package com.dawnrock.ddd.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Currency;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class RevaluationTests {

    private static final Currency GBP = Currency.getInstance("GBP");
    private static final Currency USD = Currency.getInstance("USD");
    private static final Currency EUR = Currency.getInstance("EUR");
    private static final LocalDate DAY = LocalDate.of(2026, 12, 7);

    @Test
    @DisplayName("Una revalorización lleva la divisa, el tipo y la fecha del tipo")
    void aRevaluationCarriesTheCurrencyTheRateAndItsDate() {
        Revaluation revaluation = new Revaluation(GBP, new BigDecimal("1.19"), DAY);

        assertThat(revaluation.currency()).isEqualTo(GBP);
        assertThat(revaluation.rate()).isEqualByComparingTo("1.19");
        assertThat(revaluation.rateDate()).isEqualTo(DAY);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1.17", "1E-13"})
    @DisplayName("El tipo debe ser positivo, también con los 12 decimales que se guardan")
    void theRateMustBePositive(String rate) {
        assertThatIllegalArgumentException().isThrownBy(() -> new Revaluation(GBP, new BigDecimal(rate), DAY));
    }

    @Test
    @DisplayName("La divisa revalorizada no puede ser el euro, que es la del libro")
    void theCurrencyCannotBeTheLedgerCurrency() {
        assertThatIllegalArgumentException().isThrownBy(() -> new Revaluation(EUR, BigDecimal.ONE, DAY));
    }

    @Test
    @DisplayName("La divisa, el tipo y la fecha son obligatorios")
    void theCurrencyTheRateAndTheDateAreRequired() {
        assertThatNullPointerException().isThrownBy(() -> new Revaluation(null, BigDecimal.ONE, DAY));
        assertThatNullPointerException().isThrownBy(() -> new Revaluation(GBP, null, DAY));
        assertThatNullPointerException().isThrownBy(() -> new Revaluation(GBP, BigDecimal.ONE, null));
    }

    @Test
    @DisplayName("El tipo se redondea a 12 decimales, como el de un cambio")
    void theRateIsRoundedToTwelveDecimals() {
        Revaluation revaluation = new Revaluation(GBP, new BigDecimal("1.1234567890125"), DAY);

        assertThat(revaluation.rate().scale()).isEqualTo(ExchangeRate.MAX_RATE_DIGITS);
    }

    @Test
    @DisplayName("La misma divisa y la misma fecha dan la misma fuente, aunque el tipo cambie (R46)")
    void theSameCurrencyAndDateGiveTheSameSource() {
        JournalSource first = new Revaluation(GBP, new BigDecimal("1.19"), DAY).source();
        JournalSource second = new Revaluation(GBP, new BigDecimal("1.20"), DAY).source();

        assertThat(first).isEqualTo(second);
        assertThat(first.kind()).isEqualTo(JournalSource.Kind.REVALUATION);
    }

    @Test
    @DisplayName("Otra fecha o otra divisa dan otra fuente")
    void anotherDateOrCurrencyGiveAnotherSource() {
        JournalSource source = new Revaluation(GBP, new BigDecimal("1.19"), DAY).source();

        assertThat(new Revaluation(GBP, new BigDecimal("1.19"), DAY.plusDays(1)).source()).isNotEqualTo(source);
        assertThat(new Revaluation(USD, new BigDecimal("1.19"), DAY).source()).isNotEqualTo(source);
    }

    @Test
    @DisplayName("Se crea desde el tipo de cambio de la divisa al euro; desde otro par se rechaza")
    void itIsCreatedFromTheRateOfTheCurrencyToTheEuro() {
        Revaluation revaluation = Revaluation.of(new ExchangeRate(GBP, EUR, new BigDecimal("1.19"), DAY));

        assertThat(revaluation).isEqualTo(new Revaluation(GBP, new BigDecimal("1.19"), DAY));
        assertThatIllegalArgumentException()
                .isThrownBy(() -> Revaluation.of(new ExchangeRate(EUR, GBP, new BigDecimal("0.84"), DAY)));
    }
}
