package com.dawnrock.ddd.adapter.in;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.dawnrock.ddd.domain.model.Translatable;

/**
 * Los errores de los adaptadores de entrada que ve el usuario (alta, inicio de sesión, vínculo con Auth0) llevan un
 * código y sus datos (#224, ADR 0029), igual que los del dominio y de la aplicación; {@code getMessage()} sigue siendo
 * el texto en español.
 */
class AdapterErrorCodesTests {

    @Test
    @DisplayName("Un usuario ya existente lleva el usuario")
    void aTakenUsernameCarriesTheUsername() {
        assertTranslatable(new UsernameTakenException("ada"), "error.username.taken", "ada");
    }

    @Test
    @DisplayName("Demasiadas altas y demasiados intentos no llevan datos")
    void tooManySignUpsAndTooManyAttemptsCarryNoData() {
        assertTranslatable(new TooManySignUpsException(Duration.ofMinutes(5)), "error.sign-up.too-many");
        assertTranslatable(new TooManyLoginAttemptsException(Duration.ofMinutes(5)), "error.login.too-many-attempts");
    }

    @Test
    @DisplayName("Un usuario ya vinculado lleva el usuario y el proveedor")
    void anAlreadyLinkedUserCarriesTheUsernameAndTheProvider() {
        assertTranslatable(new IdentityAlreadyLinkedException("auth0", "ada"), "error.identity.already-linked",
                "ada", "auth0");
    }

    @Test
    @DisplayName("Una identidad pendiente caducada lleva el proveedor")
    void anExpiredPendingIdentityCarriesTheProvider() {
        assertTranslatable(new PendingIdentityExpiredException("auth0"), "error.identity.pending-expired", "auth0");
    }

    private static void assertTranslatable(Exception error, String code, Object... arguments) {
        assertThat(error).isInstanceOf(Translatable.class);
        Translatable translatable = (Translatable) error;
        assertThat(translatable.messageCode()).isEqualTo(code);
        assertThat(translatable.messageArguments()).containsExactly(arguments);
    }
}
