package com.dawnrock.ddd.adapter.in;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Operación de dinero rechazada por el límite por operación (ADR 0037): lleva el tiempo que falta y un código de
 * mensaje que no dice qué límite se alcanzó.
 */
class TooManyOperationsExceptionTests {

    @Test
    @DisplayName("Lleva el tiempo de espera y el código del mensaje, sin argumentos")
    void itCarriesTheWaitAndTheMessageCode() {
        TooManyOperationsException exception = new TooManyOperationsException(Duration.ofSeconds(45));

        assertThat(exception.retryAfter()).isEqualTo(Duration.ofSeconds(45));
        assertThat(exception.messageCode()).isEqualTo("error.operation.too-many");
        assertThat(exception.messageArguments()).isEmpty();
    }
}
