package com.dawnrock.ddd.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Los errores de aplicación que ve el usuario (cuenta inexistente, operación no permitida) llevan un código y sus datos
 * (#224, ADR 0029) para que el adaptador de entrada los traduzca; {@code getMessage()} sigue siendo el texto en español.
 */
class ApplicationErrorCodesTests {

    private static final UUID ID = UUID.fromString("11111111-2222-3333-4444-555555555555");

    @Test
    @DisplayName("Una cuenta inexistente lleva su id")
    void aMissingAccountCarriesItsId() {
        var error = new AccountNotFoundException(ID);

        assertThat(error.messageCode()).isEqualTo("error.account.not-found");
        assertThat(error.messageArguments()).containsExactly(ID.toString());
        assertThat(error).hasMessage("No existe la cuenta " + ID);
    }

    @Test
    @DisplayName("Una cuenta de destino inexistente lleva su número")
    void aMissingTargetAccountCarriesItsNumber() {
        var error = new TargetAccountNotFoundException("ES9121000418450200051332");

        assertThat(error.messageCode()).isEqualTo("error.target-account.not-found");
        assertThat(error.messageArguments()).containsExactly("ES9121000418450200051332");
    }

    @Test
    @DisplayName("Cada operación reservada a administradores tiene su código")
    void everyAdminOnlyOperationHasItsCode() {
        assertThat(ForbiddenOperationException.openAccounts().messageCode())
                .isEqualTo("error.forbidden.open-accounts");
        assertThat(ForbiddenOperationException.openAccounts()).hasMessage("Solo un administrador puede abrir cuentas");
        assertThat(ForbiddenOperationException.regenerateAccountNumber().messageCode())
                .isEqualTo("error.forbidden.regenerate-account-number");
        assertThat(ForbiddenOperationException.regenerateAccountNumber())
                .hasMessage("Solo un administrador puede generar un nuevo número de cuenta");
    }

    @Test
    @DisplayName("Quien no es cliente lleva su usuario")
    void someoneWhoIsNotACustomerCarriesTheUsername() {
        var error = new NotACustomerException("ada");

        assertThat(error.messageCode()).isEqualTo("error.not-a-customer");
        assertThat(error.messageArguments()).containsExactly("ada");
    }
}
