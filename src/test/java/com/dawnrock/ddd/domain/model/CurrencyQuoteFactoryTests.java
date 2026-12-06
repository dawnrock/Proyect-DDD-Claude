package com.dawnrock.ddd.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Currency;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.dawnrock.ddd.support.TestAccounts;

class CurrencyQuoteFactoryTests {

    private static final Currency EURO = Currency.getInstance("EUR");
    private static final Currency POUND = Currency.getInstance("GBP");
    private static final Currency DOLLAR = Currency.getInstance("USD");
    private static final LocalDate RATE_DATE = LocalDate.of(2026, 12, 4);
    private static final Instant NOW = Instant.parse("2026-12-06T10:00:00Z");
    private static final MonetaryAmount HUNDRED_POUNDS = new MonetaryAmount(new BigDecimal("100.00"), POUND);

    /** Un proveedor de prueba que solo conoce GBP → EUR y registra lo que se le pregunta. */
    private static final class StubProvider implements ExchangeRateProvider {

        private final List<String> asked = new ArrayList<>();
        private RuntimeException failure;

        @Override
        public Optional<ExchangeRate> currentRate(Currency from, Currency to) {
            asked.add(from.getCurrencyCode() + "->" + to.getCurrencyCode());
            if (failure != null) {
                throw failure;
            }
            return from.equals(POUND) && to.equals(EURO)
                    ? Optional.of(new ExchangeRate(POUND, EURO, new BigDecimal("1.17"), RATE_DATE))
                    : Optional.empty();
        }
    }

    private final StubProvider provider = new StubProvider();
    private final CurrencyQuoteFactory factory =
            new CurrencyQuoteFactory(provider, new BigDecimal("0.005"), Duration.ofSeconds(30));
    private final CheckingAccount account = TestAccounts.anAccount().initialDeposit("500.00").open();

    @Test
    @DisplayName("Cotiza con el tipo del proveedor, el margen y la validez recibidos (R34)")
    void itQuotesWithTheProviderRateAndTheMarginAndValidityItWasGiven() {
        CurrencyQuote quote = factory.quote(account, HUNDRED_POUNDS, NOW);

        assertThat(quote.accountId()).isEqualTo(account.id());
        assertThat(quote.originalAmount()).isEqualTo(HUNDRED_POUNDS);
        assertThat(quote.marketRate().rate()).isEqualByComparingTo("1.17");
        assertThat(quote.margin()).isEqualByComparingTo("0.005");
        assertThat(quote.appliedRate()).isEqualByComparingTo("1.16415");
        assertThat(quote.convertedAmount()).isEqualTo(MonetaryAmount.euros("116.42"));
        assertThat(quote.quotedAt()).isEqualTo(NOW);
        assertThat(quote.expiresAt()).isEqualTo(NOW.plusSeconds(30));
        assertThat(provider.asked).containsExactly("GBP->EUR");
    }

    @Test
    @DisplayName("No se cotiza la divisa de la propia cuenta y no se pregunta al proveedor (R34)")
    void theAccountsOwnCurrencyIsNotQuotedAndTheProviderIsNotAsked() {
        assertThatExceptionOfType(UnsupportedCurrencyPairException.class)
                .isThrownBy(() -> factory.quote(account, MonetaryAmount.euros("100.00"), NOW))
                .satisfies(error -> {
                    assertThat(error.messageCode()).isEqualTo("error.currency-pair.unsupported");
                    assertThat(error.messageArguments()).containsExactly("EUR", "EUR");
                });
        assertThat(provider.asked).isEmpty();
    }

    @Test
    @DisplayName("Un par que el proveedor no conoce no se cotiza (R34)")
    void aPairTheProviderDoesNotKnowIsNotQuoted() {
        MonetaryAmount dollars = new MonetaryAmount(new BigDecimal("100.00"), DOLLAR);

        assertThatExceptionOfType(UnsupportedCurrencyPairException.class)
                .isThrownBy(() -> factory.quote(account, dollars, NOW))
                .satisfies(error -> assertThat(error.messageArguments()).containsExactly("USD", "EUR"));
    }

    @Test
    @DisplayName("Si el proveedor no responde, el error se propaga tal cual")
    void ifTheProviderDoesNotAnswerTheErrorPropagates() {
        provider.failure = new ExchangeRateUnavailableException("tiempo de espera agotado", null);

        assertThatExceptionOfType(ExchangeRateUnavailableException.class)
                .isThrownBy(() -> factory.quote(account, HUNDRED_POUNDS, NOW))
                .satisfies(error -> assertThat(error.messageCode()).isEqualTo("error.exchange-rate.unavailable"));
    }

    @Test
    @DisplayName("La factoría exige sus colaboradores, un margen válido y una validez positiva")
    void theFactoryRequiresItsCollaboratorsAValidMarginAndAPositiveValidity() {
        assertThatNullPointerException().isThrownBy(
                () -> new CurrencyQuoteFactory(null, new BigDecimal("0.005"), Duration.ofSeconds(30)));
        assertThatNullPointerException().isThrownBy(
                () -> new CurrencyQuoteFactory(provider, null, Duration.ofSeconds(30)));
        assertThatNullPointerException().isThrownBy(
                () -> new CurrencyQuoteFactory(provider, new BigDecimal("0.005"), null));
        assertThatExceptionOfType(IllegalArgumentException.class).isThrownBy(
                () -> new CurrencyQuoteFactory(provider, new BigDecimal("1"), Duration.ofSeconds(30)));
        assertThatExceptionOfType(IllegalArgumentException.class).isThrownBy(
                () -> new CurrencyQuoteFactory(provider, new BigDecimal("0.005"), Duration.ZERO));
    }

    @Test
    @DisplayName("La cuenta, el importe y el instante son obligatorios")
    void theAccountTheAmountAndTheInstantAreRequired() {
        assertThatNullPointerException().isThrownBy(() -> factory.quote(null, HUNDRED_POUNDS, NOW));
        assertThatNullPointerException().isThrownBy(() -> factory.quote(account, null, NOW));
        assertThatNullPointerException().isThrownBy(() -> factory.quote(account, HUNDRED_POUNDS, null));
    }
}
