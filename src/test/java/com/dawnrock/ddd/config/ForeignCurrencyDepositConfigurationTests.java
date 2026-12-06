package com.dawnrock.ddd.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.dawnrock.ddd.adapter.out.persistence.PersistenceTestAdapters;
import com.dawnrock.ddd.application.ForeignCurrencyDepositCommands;
import com.dawnrock.ddd.domain.model.CurrencyQuoteFactory;
import com.dawnrock.ddd.domain.model.DomainEventPublisher;

/** Como {@code DomainConfigurationTests}: los métodos {@code @Bean} se llaman directamente, sin Spring. */
class ForeignCurrencyDepositConfigurationTests {

    private final ForeignCurrencyDepositConfiguration configuration = new ForeignCurrencyDepositConfiguration();

    @Test
    @DisplayName("Construye la factoría de cotizaciones con el margen y la validez de la política del banco")
    void buildsTheQuoteFactoryWithTheBankPolicy() {
        CurrencyQuoteFactory factory = configuration.currencyQuoteFactory((from, to) -> Optional.empty(),
                new QuotePolicyProperties(new BigDecimal("0.01"), Duration.ofSeconds(45)));

        assertThat(factory).isNotNull();
    }

    @Test
    @DisplayName("La política del banco por defecto es un margen del 0,5 % y 30 segundos de validez")
    void theDefaultBankPolicyIsAHalfPercentMarginAndThirtySeconds() {
        QuotePolicyProperties policy = new QuotePolicyProperties(null, null);

        assertThat(policy.margin()).isEqualByComparingTo("0.005");
        assertThat(policy.quoteValidity()).isEqualTo(Duration.ofSeconds(30));
    }

    @Test
    @DisplayName("Construye el ingreso en otra divisa, que ofrece su puerto de entrada")
    void buildsTheForeignCurrencyDepositWithItsInputPort() {
        CurrencyQuoteFactory factory = configuration.currencyQuoteFactory((from, to) -> Optional.empty(),
                new QuotePolicyProperties(null, null));

        Object service = configuration.foreignCurrencyDepositService(PersistenceTestAdapters.accounts(),
                PersistenceTestAdapters.ownership(), PersistenceTestAdapters.quotes(), mock(DomainEventPublisher.class),
                factory, Clock.systemUTC(), PersistenceTestAdapters.unitOfWork());

        assertThat(service).isInstanceOf(ForeignCurrencyDepositCommands.class);
    }
}
