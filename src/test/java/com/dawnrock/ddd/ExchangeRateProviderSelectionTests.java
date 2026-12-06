package com.dawnrock.ddd;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.health.contributor.Status;
import org.springframework.boot.health.actuate.endpoint.HealthEndpoint;
import org.springframework.context.ConfigurableApplicationContext;

import com.dawnrock.ddd.application.ForeignCurrencyDepositCommands;
import com.dawnrock.ddd.domain.model.ExchangeRateProvider;

/**
 * El proveedor de tipos de cambio se elige con {@code app.exchange-rates.provider} (#257): la tabla fija por defecto y
 * Frankfurter al pedirlo. Arrancan el contexto completo con cada uno, sin llamar a ningún servicio externo (el
 * proveedor real solo consulta cuando alguien cotiza).
 */
class ExchangeRateProviderSelectionTests {

    private static SpringApplicationBuilder application() {
        return new SpringApplicationBuilder(DddLabApplication.class)
                .web(WebApplicationType.SERVLET)
                .properties("server.port=0")
                .logStartupInfo(false);
    }

    @Test
    @DisplayName("Por defecto la aplicación arranca con el proveedor simulado y está UP")
    void byDefaultTheApplicationStartsWithTheFakeProviderAndIsUp() {
        try (ConfigurableApplicationContext context = application().run()) {
            assertThat(context.getBean(ExchangeRateProvider.class)).extracting(provider -> provider.getClass().getSimpleName())
                    .isEqualTo("FakeExchangeRateProvider");
            assertThat(context.getBean(ForeignCurrencyDepositCommands.class)).isNotNull();
            assertThat(context.getBean(HealthEndpoint.class).health().getStatus()).isEqualTo(Status.UP);
        }
    }

    @Test
    @DisplayName("Con app.exchange-rates.provider=frankfurter arranca con el proveedor real y está UP")
    void withTheFrankfurterProviderTheApplicationStartsWithTheRealOneAndIsUp() {
        try (ConfigurableApplicationContext context = application().run("--app.exchange-rates.provider=frankfurter")) {
            assertThat(context.getBean(ExchangeRateProvider.class)).extracting(provider -> provider.getClass().getSimpleName())
                    .isEqualTo("FrankfurterExchangeRateProvider");
            assertThat(context.getBean(HealthEndpoint.class).health().getStatus()).isEqualTo(Status.UP);
        }
    }
}
