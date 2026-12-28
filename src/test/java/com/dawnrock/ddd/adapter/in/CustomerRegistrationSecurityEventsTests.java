package com.dawnrock.ddd.adapter.in;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;

import com.dawnrock.ddd.adapter.in.RecordingSecurityEvents.Recorded;
import com.dawnrock.ddd.adapter.out.persistence.PersistenceTestAdapters;
import com.dawnrock.ddd.application.SignUpCommand;
import com.dawnrock.ddd.domain.model.DuplicateCustomerException;
import com.dawnrock.ddd.support.ApplicationServicesFixture;
import com.dawnrock.ddd.support.CommandBuilders;

/**
 * Los eventos de seguridad del alta (#232, ADR 0031): cada alta rechazada por el límite y el fallo que llena el límite
 * de sondeo dejan un evento, con un motivo constante y sin datos del cliente; los demás fallos, ninguno. El formato de
 * la línea lo prueba {@code SecurityEventsTests}.
 */
class CustomerRegistrationSecurityEventsTests {

    private static final String PASSWORD = "demo-1234";
    private static final String IP = "203.0.113.5";
    private static final Recorded REJECTED = new Recorded(SecurityEvent.SIGN_UP_REJECTED, "limit-reached");
    private static final Recorded PROBING_LOCKED =
            new Recorded(SecurityEvent.SIGN_UP_PROBING_LOCKED, "too-many-failures");

    private final RecordingSecurityEvents events = new RecordingSecurityEvents();
    private final InMemoryUserDetailsManager users = new InMemoryUserDetailsManager();

    /** Una alta por IP, mil en total y dos fallos que revelan datos por IP, en una hora. */
    private final CustomerRegistration registration = registration(new SignUpLimitProperties(1, 1_000,
            Duration.ofHours(1), 2));

    private CustomerRegistration registration(SignUpLimitProperties limits) {
        SignUpLimit limit = new SignUpLimit(limits, Clock.fixed(Instant.parse("2026-11-23T10:00:00Z"), ZoneOffset.UTC));
        ApplicationServicesFixture fixture =
                ApplicationServicesFixture.builder().accounts(PersistenceTestAdapters.accounts()).build();
        return new CustomerRegistration(fixture.accountOpeningService(), fixture.queryService(), users,
                new SecuritySupport().passwordEncoder(), limit, events,
                new InMemoryExternalIdentities(users::userExists), Clock.systemUTC(), new AuthProperties(true),
                PersistenceTestAdapters.unitOfWork());
    }

    private static CommandBuilders.SignUpBuilder margaret() {
        return CommandBuilders.signUp()
                .fullName("Margaret Hamilton")
                .taxId("00000000T")
                .email("margaret@example.com")
                .username("margaret")
                .initialDeposit(new BigDecimal("100.00"));
    }

    private static CommandBuilders.SignUpBuilder another() {
        return margaret().taxId("12345678Z").username("otra").email("otra@example.com");
    }

    @Test
    @DisplayName("Cada alta rechazada por el límite deja un evento SIGN_UP_REJECTED, y un alta que falla por otra causa ninguno")
    void eachRejectedSignUpLeavesOneEventAndOtherFailuresNone() {
        registration.register(margaret().build(), PASSWORD, IP);
        assertThatExceptionOfType(IllegalArgumentException.class)
                .isThrownBy(() -> registration.register(another().build(), "corta12", "198.51.100.9"));
        assertThat(events.recorded()).isEmpty();

        SignUpCommand other = another().build();
        assertThatExceptionOfType(TooManySignUpsException.class)
                .isThrownBy(() -> registration.register(other, PASSWORD, IP));
        assertThatExceptionOfType(TooManySignUpsException.class)
                .isThrownBy(() -> registration.register(other, PASSWORD, IP));

        assertThat(events.recorded()).containsExactly(REJECTED, REJECTED);
    }

    @Test
    @DisplayName("El fallo que llena el sondeo deja un SIGN_UP_PROBING_LOCKED, y el alta rechazada después un SIGN_UP_REJECTED")
    void theProbingLockAndTheLaterRejectionLeaveOneEventEach() {
        registration.register(margaret().build(), PASSWORD, "198.51.100.1");

        assertThatExceptionOfType(UsernameTakenException.class)
                .isThrownBy(() -> registration.register(another().username("margaret").build(), PASSWORD, IP));
        assertThat(events.recorded()).isEmpty();
        assertThatExceptionOfType(DuplicateCustomerException.class)
                .isThrownBy(() -> registration.register(margaret().username("otra").build(), PASSWORD, IP));
        assertThatExceptionOfType(TooManySignUpsException.class)
                .isThrownBy(() -> registration.register(another().build(), PASSWORD, IP));

        // Los motivos son constantes: ni el usuario, ni el correo, ni el documento
        assertThat(events.recorded()).containsExactly(PROBING_LOCKED, REJECTED);
    }
}
