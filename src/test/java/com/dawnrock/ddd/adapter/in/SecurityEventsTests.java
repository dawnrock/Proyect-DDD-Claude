package com.dawnrock.ddd.adapter.in;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.time.Duration;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import com.dawnrock.ddd.application.SecurityAlerts;
import com.dawnrock.ddd.support.MutableClock;

/** Los eventos de seguridad (#232, ADR 0031): una línea con formato común en el logger {@code security}, sin datos personales. */
@ExtendWith(OutputCaptureExtension.class)
class SecurityEventsTests {

    private static final String IP = "203.0.113.7";
    private static final Pattern LINE =
            Pattern.compile("WARN\\s.*\\bsecurity\\b.*event=LOGIN_LOCKED origin=([0-9a-f]{12}) reason=too-many-failures");

    private final OriginPseudonym origins = new OriginPseudonym();
    private final SecurityEvents events = SecurityEventsFixture.withoutAlerts(origins);

    @Nested
    @DisplayName("El formato común")
    class CommonFormat {

        @Test
        @DisplayName("deja una sola línea WARN en el logger security con el evento, el origen y el motivo, sin la IP")
        void writesOneWarnLineWithEventOriginAndReasonButNotTheIp(CapturedOutput output) {
            events.record(SecurityEvent.LOGIN_LOCKED, IP, "too-many-failures");

            Matcher line = LINE.matcher(output.getAll());
            assertThat(line.find()).isTrue();
            assertThat(line.group(1)).isEqualTo(origins.of(IP));
            assertThat(line.find()).isFalse();
            assertThat(output.getAll()).doesNotContain(IP);
        }

        @Test
        @DisplayName("limpia un motivo con saltos de línea o más largo de 64 caracteres")
        void cleansAReasonWithLineBreaksOrLongerThanTheLimit(CapturedOutput output) {
            events.record(SecurityEvent.AUTH0_LOGIN_FAILED, IP, "bad\r\nevent=FAKE " + "x".repeat(100));

            String line = output.getAll().lines().filter(l -> l.contains("event=AUTH0_LOGIN_FAILED"))
                    .findFirst().orElseThrow();
            String reason = line.substring(line.indexOf("reason=") + "reason=".length()).strip();
            assertThat(reason).matches("[A-Za-z0-9._-]{64}").startsWith("bad__event_FAKE_");
            assertThat(output.getAll()).doesNotContain("event=FAKE");
        }

        @Test
        @DisplayName("da un guion como motivo cuando no lo hay")
        void writesADashWhenThereIsNoReason(CapturedOutput output) {
            events.record(SecurityEvent.API_TOKEN_REJECTED, null, null);

            assertThat(output.getAll()).containsPattern("event=API_TOKEN_REJECTED origin=[0-9a-f]{12} reason=-");
        }
    }

    @Nested
    @DisplayName("El seudónimo del origen")
    class OriginPseudonymRules {

        @Test
        @DisplayName("es el mismo para la misma IP y para otra IPv6 del mismo /64")
        void isTheSameForTheSameIpAndTheSamePrefix() {
            assertThat(origins.of(IP)).isEqualTo(origins.of(IP)).matches("[0-9a-f]{12}");
            assertThat(origins.of("2001:db8:1:2::1")).isEqualTo(origins.of("2001:db8:1:2:ffff::9"));
        }

        @Test
        @DisplayName("cambia con otra IP")
        void changesWithAnotherIp() {
            assertThat(origins.of(IP)).isNotEqualTo(origins.of("203.0.113.8"));
        }

        @Test
        @DisplayName("cambia en otro arranque, porque la clave no se guarda")
        void changesOnAnotherStart() {
            assertThat(new OriginPseudonym().of(IP)).isNotEqualTo(origins.of(IP));
        }
    }

    @Nested
    @DisplayName("El aviso, con 10 eventos en 10 minutos")
    class Alerts {

        private static final int THRESHOLD = 10;
        private static final Duration WINDOW = Duration.ofMinutes(10);

        private final MutableClock clock = new MutableClock();
        private final SecurityAlerts port = mock(SecurityAlerts.class);
        private final SecurityEvents alerting =
                new SecurityEvents(origins, new SecurityAlertsProperties(THRESHOLD, WINDOW), port, clock);

        private void recordTimes(SecurityEvent type, int times) {
            for (int i = 0; i < times; i++) {
                alerting.record(type, IP, "x");
            }
        }

        @Test
        @DisplayName("no salta con el noveno evento y salta una sola vez con el décimo")
        void doesNotFireOnTheNinthAndFiresOnceOnTheTenth() {
            recordTimes(SecurityEvent.API_TOKEN_REJECTED, THRESHOLD - 1);
            verifyNoInteractions(port);

            recordTimes(SecurityEvent.API_TOKEN_REJECTED, 1);
            verify(port).alert("API_TOKEN_REJECTED", THRESHOLD, WINDOW);

            recordTimes(SecurityEvent.API_TOKEN_REJECTED, 5);
            verify(port, times(1)).alert(anyString(), anyInt(), any());
        }

        @Test
        @DisplayName("no cuenta los eventos más antiguos que la ventana")
        void ignoresEventsOlderThanTheWindow() {
            recordTimes(SecurityEvent.LOGIN_LOCKED, THRESHOLD - 1);
            clock.advance(WINDOW);
            recordTimes(SecurityEvent.LOGIN_LOCKED, 1);

            verifyNoInteractions(port);
        }

        @Test
        @DisplayName("cuenta cada tipo de evento por separado")
        void countsEachTypeApart() {
            recordTimes(SecurityEvent.LOGIN_LOCKED, THRESHOLD - 1);
            recordTimes(SecurityEvent.SIGN_UP_REJECTED, THRESHOLD - 1);

            verifyNoInteractions(port);
        }

        @Test
        @DisplayName("vuelve a poder saltar pasada una ventana")
        void canFireAgainAfterOneWindow() {
            recordTimes(SecurityEvent.LOGIN_LOCKED, THRESHOLD);
            clock.advance(WINDOW.minusSeconds(1));
            recordTimes(SecurityEvent.LOGIN_LOCKED, THRESHOLD);
            verify(port, times(1)).alert(anyString(), anyInt(), any());

            clock.advance(Duration.ofSeconds(1));
            recordTimes(SecurityEvent.LOGIN_LOCKED, THRESHOLD);
            verify(port, times(2)).alert("LOGIN_LOCKED", THRESHOLD, WINDOW);
        }

        @Test
        @DisplayName("un puerto que falla no rompe el registro del evento")
        void aFailingPortDoesNotBreakTheRecord(CapturedOutput output) {
            doThrow(new IllegalStateException("caído")).when(port).alert(anyString(), anyInt(), any());

            assertThatNoException().isThrownBy(() -> recordTimes(SecurityEvent.LOGIN_LOCKED, THRESHOLD));
            assertThat(output.getAll()).contains("IllegalStateException");
        }
    }

    @Nested
    @DisplayName("La configuración del aviso")
    class AlertProperties {

        @Test
        @DisplayName("por defecto es de 10 eventos en 10 minutos")
        void defaultsToTenEventsInTenMinutes() {
            SecurityAlertsProperties properties = new SecurityAlertsProperties(null, null);

            assertThat(properties.threshold()).isEqualTo(10);
            assertThat(properties.window()).isEqualTo(Duration.ofMinutes(10));
        }

        @Test
        @DisplayName("un umbral o una ventana que no son positivos impiden arrancar")
        void aNonPositiveThresholdOrWindowFailsTheStart() {
            assertThatIllegalStateException().isThrownBy(() -> new SecurityAlertsProperties(0, null));
            assertThatIllegalStateException().isThrownBy(() -> new SecurityAlertsProperties(null, Duration.ZERO));
        }

        @Test
        @DisplayName("un umbral por encima de 1000 impide arrancar, para que la memoria de los contadores quede acotada")
        void aThresholdAboveOneThousandFailsTheStart() {
            assertThatIllegalStateException().isThrownBy(() -> new SecurityAlertsProperties(1001, null));
            assertThat(new SecurityAlertsProperties(1000, null).threshold()).isEqualTo(1000);
        }
    }
}
