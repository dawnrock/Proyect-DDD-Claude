package com.dawnrock.ddd.adapter.in;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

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
}
