package com.dawnrock.ddd.adapter.out.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.context.properties.bind.BindException;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

/** La configuración del outbox (#165, #298), leída como la lee Spring de {@code application.properties}. */
class OutboxPropertiesTests {

    private static OutboxProperties bind(Map<String, String> values) {
        return new Binder(new MapConfigurationPropertySource(values))
                .bindOrCreate("app.events.outbox", OutboxProperties.class);
    }

    @Test
    @DisplayName("Sin configurar, hay cinco intentos con esperas de 10 s, 1 min, 5 min y 30 min")
    void withoutConfigurationThereAreFiveAttemptsWithGrowingWaits() {
        assertThat(bind(Map.of()).retryDelays()).containsExactly(Duration.ofSeconds(10), Duration.ofMinutes(1),
                Duration.ofMinutes(5), Duration.ofMinutes(30));
    }

    @Test
    @DisplayName("Las esperas se escriben separadas por comas")
    void theWaitsAreWrittenSeparatedByCommas() {
        assertThat(bind(Map.of("app.events.outbox.retry-delays", "1s,2m")).retryDelays())
                .containsExactly(Duration.ofSeconds(1), Duration.ofMinutes(2));
    }

    @Test
    @DisplayName("Una lista vacía deja un solo intento")
    void anEmptyListLeavesASingleAttempt() {
        assertThat(bind(Map.of("app.events.outbox.retry-delays", "")).retryDelays()).isEqualTo(List.of());
    }

    @ParameterizedTest
    @ValueSource(strings = {"-1s", "10s,-1m"})
    @DisplayName("Una espera negativa no arranca")
    void aNegativeWaitDoesNotStart(String delays) {
        assertThatExceptionOfType(BindException.class)
                .isThrownBy(() -> bind(Map.of("app.events.outbox.retry-delays", delays)))
                .withRootCauseInstanceOf(IllegalStateException.class)
                .havingRootCause().withMessageContaining("esperas");
    }
}
