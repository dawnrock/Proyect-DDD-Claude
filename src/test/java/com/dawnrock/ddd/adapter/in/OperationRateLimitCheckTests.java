package com.dawnrock.ddd.adapter.in;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.time.Clock;
import java.time.Duration;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * La comprobación del límite por operación (ADR 0037): deja pasar si hay sitio y, si no, registra el rechazo como
 * evento de seguridad y lanza {@link TooManyOperationsException}.
 */
class OperationRateLimitCheckTests {

    private static final String IP = "203.0.113.5";
    private static final String USER = "ada";

    private RecordingSecurityEvents events;
    private OperationRateLimitCheck check;

    @BeforeEach
    void setUp() {
        events = new RecordingSecurityEvents();
        OperationRateLimit limit =
                new OperationRateLimit(new OperationRateLimitProperties(1, 1, 1, Duration.ofMinutes(1)), Clock.systemUTC());
        check = new OperationRateLimitCheck(limit, events);
    }

    @Test
    @DisplayName("Con sitio deja pasar y no registra ningún evento")
    void withRoomItPassesAndRecordsNothing() {
        check.check(IP, USER);

        assertThat(events.count(SecurityEvent.OPERATION_RATE_LIMITED)).isZero();
    }

    @Test
    @DisplayName("Superado el límite, registra un evento y lanza la excepción con el tiempo de espera")
    void overTheLimitItRecordsAnEventAndThrows() {
        check.check(IP, USER);

        assertThatExceptionOfType(TooManyOperationsException.class)
                .isThrownBy(() -> check.check(IP, USER))
                .matches(exception -> !exception.retryAfter().isNegative());
        assertThat(events.count(SecurityEvent.OPERATION_RATE_LIMITED)).isEqualTo(1);
    }
}
