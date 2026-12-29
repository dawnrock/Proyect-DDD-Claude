package com.dawnrock.ddd.adapter.in;

import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.time.Clock;
import java.time.Duration;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

/**
 * El guardián del límite por operación (ADR 0037): resuelve la IP de la petición en curso y delega en la comprobación,
 * de modo que el adaptador de entrada solo le pasa el usuario.
 */
class OperationRateLimitGuardTests {

    @Test
    @DisplayName("Aplica el límite a la petición en curso: la segunda operación del mismo usuario se rechaza")
    void itEnforcesTheLimitForTheCurrentRequest() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("203.0.113.5");
        OperationRateLimitCheck check = new OperationRateLimitCheck(
                new OperationRateLimit(new OperationRateLimitProperties(1, 1, 1, Duration.ofMinutes(1)), Clock.systemUTC()),
                new RecordingSecurityEvents());
        OperationRateLimitGuard guard = new OperationRateLimitGuard(check, new ClientIpResolver(List.of()), request);

        guard.check("ada");

        assertThatExceptionOfType(TooManyOperationsException.class).isThrownBy(() -> guard.check("ada"));
    }
}
