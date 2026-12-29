package com.dawnrock.ddd.adapter.in;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * Límite de peticiones por operación de dinero (ADR 0037): cuenta por usuario, por IP (IPv6 por /64) y en total en una
 * ventana deslizante. Aquí, 3 por usuario, 4 por IP y 10 en total por minuto.
 */
class OperationRateLimitTests {

    private static final String IP = "203.0.113.5";
    private static final String OTHER_IP = "203.0.113.6";
    private static final String USER = "ada";
    private static final String OTHER_USER = "grace";
    private static final Duration WINDOW = Duration.ofMinutes(1);

    private MovableClock clock;
    private OperationRateLimit limit;

    @BeforeEach
    void setUp() {
        clock = new MovableClock(Instant.parse("2026-12-29T10:00:00Z"));
        limit = new OperationRateLimit(new OperationRateLimitProperties(3, 4, 10, WINDOW), clock);
    }

    @Nested
    @DisplayName("Por usuario")
    class PerUser {

        @Test
        @DisplayName("Un usuario puede hacer 3 operaciones; la cuarta se rechaza con el tiempo que falta")
        void theFourthOperationOfAUserIsRejected() {
            register(USER, IP, 3);

            assertThat(limit.register(IP, USER)).contains(WINDOW);
        }

        @Test
        @DisplayName("El límite de un usuario no afecta a otro desde la misma IP")
        void theLimitOfAUserDoesNotAffectAnother() {
            register(USER, IP, 3);

            assertThat(limit.register(IP, OTHER_USER)).isEmpty();
        }

        @Test
        @DisplayName("Pasada la ventana desde la operación más antigua, el usuario puede volver a operar")
        void afterTheWindowTheUserCanOperateAgain() {
            register(USER, IP, 3);
            clock.advance(WINDOW);

            assertThat(limit.register(IP, USER)).isEmpty();
        }
    }

    @Nested
    @DisplayName("Por IP")
    class PerIp {

        @Test
        @DisplayName("Una IP puede hacer 4 operaciones aunque sean de usuarios distintos; la quinta se rechaza")
        void theFifthOperationFromAnIpIsRejected() {
            assertThat(limit.register(IP, "u1")).isEmpty();
            assertThat(limit.register(IP, "u2")).isEmpty();
            assertThat(limit.register(IP, "u3")).isEmpty();
            assertThat(limit.register(IP, "u4")).isEmpty();

            assertThat(limit.register(IP, "u5")).contains(WINDOW);
        }

        @Test
        @DisplayName("Dos direcciones IPv6 del mismo /64 comparten la cuenta por IP")
        void twoIpv6AddressesInTheSamePrefixShareTheCount() {
            String a = "2001:db8:0:1::a";
            String b = "2001:db8:0:1:ffff::b";
            assertThat(limit.register(a, "u1")).isEmpty();
            assertThat(limit.register(b, "u2")).isEmpty();
            assertThat(limit.register(a, "u3")).isEmpty();
            assertThat(limit.register(b, "u4")).isEmpty();

            assertThat(limit.register(a, "u5")).contains(WINDOW);
        }

        @Test
        @DisplayName("Una operación rechazada no se anota: no alarga el bloqueo")
        void aRejectedOperationIsNotRecorded() {
            assertThat(limit.register(IP, "u1")).isEmpty();
            assertThat(limit.register(IP, "u2")).isEmpty();
            assertThat(limit.register(IP, "u3")).isEmpty();
            assertThat(limit.register(IP, "u4")).isEmpty();
            clock.advance(Duration.ofSeconds(30));
            assertThat(limit.register(IP, "u5")).isPresent();
            clock.advance(Duration.ofSeconds(30));

            // Caducadas las 4 del instante inicial, hay 4 huecos de nuevo: el rechazo intermedio no dejó rastro
            assertThat(limit.register(IP, "u6")).isEmpty();
            assertThat(limit.register(IP, "u7")).isEmpty();
            assertThat(limit.register(IP, "u8")).isEmpty();
            assertThat(limit.register(IP, "u9")).isEmpty();
        }
    }

    @Nested
    @DisplayName("En total")
    class Total {

        @Test
        @DisplayName("El límite total se alcanza aunque cada usuario e IP estén por debajo del suyo")
        void theTotalLimitTriggersIndependently() {
            OperationRateLimit small =
                    new OperationRateLimit(new OperationRateLimitProperties(2, 2, 2, WINDOW), clock);
            assertThat(small.register(IP, "u1")).isEmpty();
            assertThat(small.register(OTHER_IP, "u2")).isEmpty();

            // Cada usuario e IP van por su primera operación (bajo su 2), pero el total (2) ya está lleno
            assertThat(small.register("203.0.113.7", "u3")).contains(WINDOW);
        }
    }

    private void register(String username, String ip, int times) {
        for (int i = 0; i < times; i++) {
            assertThat(limit.register(ip, username)).isEmpty();
        }
    }

    private static final class MovableClock extends Clock {

        private Instant now;

        MovableClock(Instant now) {
            this.now = now;
        }

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public Instant instant() {
            return now;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }
    }
}
