package com.dawnrock.ddd;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doCallRealMethod;
import static org.mockito.Mockito.doThrow;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.provisioning.UserDetailsManager;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import com.dawnrock.ddd.adapter.in.CustomerRegistration;
import com.dawnrock.ddd.adapter.in.ExternalIdentities;
import com.dawnrock.ddd.adapter.in.IdentityAlreadyLinkedException;
import com.dawnrock.ddd.adapter.in.PendingIdentity;
import com.dawnrock.ddd.application.AccountSummary;
import com.dawnrock.ddd.application.SignUpCommand;

/**
 * El alta es todo o nada (#285): el cliente con su cuenta, su usuario y su vínculo con Auth0 van en la misma transacción.
 * Necesita la base de datos real de los tests, porque el doble en memoria de la unidad de trabajo no deshace nada.
 */
@SpringBootTest
class SignUpAtomicityTests {

    private static final List<String> TABLES = List.of("customer", "customer_username", "checking_account",
            "account_transaction", "account_owner", "users", "authorities", "external_identity", "domain_event_outbox");

    private static final String PASSWORD = "demo-1234";

    @Autowired
    private CustomerRegistration registration;

    @Autowired
    private JdbcClient jdbc;

    @MockitoSpyBean
    private ExternalIdentities identities;

    @MockitoSpyBean
    private UserDetailsManager users;

    @Test
    @DisplayName("Si falla el vínculo con Auth0 no queda nada guardado, y repetir el alta con los mismos datos funciona")
    void whenTheLinkFailsNothingRemainsAndTheSignUpCanBeRepeated() {
        SignUpCommand mary = signUp("mary", "33333333P");
        PendingIdentity pending = pending("auth0|mary");
        Map<String, Long> before = rows();
        doThrow(new DataAccessResourceFailureException("base de datos caída"))
                .when(identities).link(anyString(), anyString(), anyString());

        assertThatExceptionOfType(DataAccessResourceFailureException.class)
                .isThrownBy(() -> registration.registerWithExternalIdentity(mary, pending, "203.0.113.1"));

        assertThat(rows()).isEqualTo(before);
        doCallRealMethod().when(identities).link(anyString(), anyString(), anyString());
        AccountSummary account = registration.registerWithExternalIdentity(mary, pending, "203.0.113.1");
        assertThat(account.holderName()).isEqualTo("Mary Jackson");
        assertThat(identities.usernameOf(ExternalIdentities.AUTH0, "auth0|mary")).contains("mary");
    }

    @Test
    @DisplayName("Si otra pestaña vincula la identidad justo antes, la segunda alta se deshace entera")
    void whenAnotherTabLinksTheIdentityFirstTheSecondSignUpIsUndone() {
        SignUpCommand dorothy = signUp("dorothy", "00000000T");
        Map<String, Long> before = rows();
        doThrow(new IdentityAlreadyLinkedException(ExternalIdentities.AUTH0, "dorothy"))
                .when(identities).link(anyString(), anyString(), anyString());

        assertThatExceptionOfType(IdentityAlreadyLinkedException.class).isThrownBy(
                () -> registration.registerWithExternalIdentity(dorothy, pending("auth0|dorothy"), "203.0.113.2"));

        assertThat(rows()).isEqualTo(before);
    }

    @Test
    @DisplayName("En el alta clásica, si falla la creación del usuario no queda nada guardado y se puede repetir")
    void whenTheUserFailsInTheClassicSignUpNothingRemainsAndItCanBeRepeated() {
        SignUpCommand annie = signUp("annie", "11111111H");
        Map<String, Long> before = rows();
        doThrow(new DataAccessResourceFailureException("base de datos caída")).when(users).createUser(any());

        assertThatExceptionOfType(DataAccessResourceFailureException.class)
                .isThrownBy(() -> registration.register(annie, PASSWORD, "203.0.113.3"));

        assertThat(rows()).isEqualTo(before);
        doCallRealMethod().when(users).createUser(any());
        registration.register(annie, PASSWORD, "203.0.113.3");
        assertThat(users.userExists("annie")).isTrue();
    }

    private static SignUpCommand signUp(String username, String taxId) {
        return new SignUpCommand("Mary Jackson", taxId, username + "@example.com", username, new BigDecimal("150.00"),
                "EUR");
    }

    private static PendingIdentity pending(String subject) {
        return new PendingIdentity(ExternalIdentities.AUTH0, subject, "mary@example.com", true, Instant.now());
    }

    /** Las filas de cada tabla que toca un alta. */
    private Map<String, Long> rows() {
        return TABLES.stream().collect(Collectors.toMap(Function.identity(),
                table -> jdbc.sql("select count(*) from " + table).query(Long.class).single()));
    }
}
