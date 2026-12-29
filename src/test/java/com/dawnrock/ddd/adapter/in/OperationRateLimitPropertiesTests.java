package com.dawnrock.ddd.adapter.in;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import java.time.Duration;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Límite de peticiones por operación de dinero ({@code app.security.operations.*}, #309, ADR 0037): valores por defecto
 * y validación.
 */
class OperationRateLimitPropertiesTests {

    @Test
    @DisplayName("Sin valores toma los límites y la ventana por defecto")
    void withoutValuesItTakesTheDefaults() {
        OperationRateLimitProperties properties = new OperationRateLimitProperties(null, null, null, null);

        assertThat(properties.maxPerUser()).isEqualTo(OperationRateLimitProperties.DEFAULT_MAX_PER_USER);
        assertThat(properties.maxPerIp()).isEqualTo(OperationRateLimitProperties.DEFAULT_MAX_PER_IP);
        assertThat(properties.maxTotal()).isEqualTo(OperationRateLimitProperties.DEFAULT_MAX_TOTAL);
        assertThat(properties.window()).isEqualTo(OperationRateLimitProperties.DEFAULT_WINDOW);
    }

    @Test
    @DisplayName("Conserva los valores que se le dan")
    void itKeepsTheGivenValues() {
        OperationRateLimitProperties properties =
                new OperationRateLimitProperties(5, 8, 100, Duration.ofSeconds(30));

        assertThat(properties.maxPerUser()).isEqualTo(5);
        assertThat(properties.maxPerIp()).isEqualTo(8);
        assertThat(properties.maxTotal()).isEqualTo(100);
        assertThat(properties.window()).isEqualTo(Duration.ofSeconds(30));
    }

    @Test
    @DisplayName("Un límite no positivo impide arrancar")
    void aNonPositiveLimitFailsToStart() {
        assertThatIllegalStateException()
                .isThrownBy(() -> new OperationRateLimitProperties(0, 40, 200, Duration.ofMinutes(1)));
        assertThatIllegalStateException()
                .isThrownBy(() -> new OperationRateLimitProperties(20, -1, 200, Duration.ofMinutes(1)));
        assertThatIllegalStateException()
                .isThrownBy(() -> new OperationRateLimitProperties(20, 40, 0, Duration.ofMinutes(1)));
    }

    @Test
    @DisplayName("Una ventana no positiva impide arrancar")
    void aNonPositiveWindowFailsToStart() {
        assertThatIllegalStateException()
                .isThrownBy(() -> new OperationRateLimitProperties(20, 40, 200, Duration.ZERO));
        assertThatIllegalStateException()
                .isThrownBy(() -> new OperationRateLimitProperties(20, 40, 200, Duration.ofSeconds(-1)));
    }

    @Test
    @DisplayName("El límite total no puede ser menor que el de una IP ni que el de un usuario")
    void theTotalCannotBeSmallerThanPerIpOrPerUser() {
        assertThatIllegalStateException()
                .isThrownBy(() -> new OperationRateLimitProperties(20, 40, 30, Duration.ofMinutes(1)));
        assertThatIllegalStateException()
                .isThrownBy(() -> new OperationRateLimitProperties(50, 40, 45, Duration.ofMinutes(1)));
    }
}
