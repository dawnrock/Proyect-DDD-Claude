package com.dawnrock.ddd.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Currency;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Las reglas de negocio incumplidas llevan un código y sus datos (#224, ADR 0029): el dominio no traduce, el adaptador
 * de entrada convierte el código en texto con el idioma de la petición.
 */
class DomainExceptionCodesTests {

    private static final AccountNumber ACCOUNT = new AccountNumber("ES9121000418450200051332");

    @Test
    @DisplayName("Divisas distintas: código y las dos divisas")
    void currencyMismatchCarriesBothCurrencies() {
        var error = new CurrencyMismatchException(Currency.getInstance("EUR"), Currency.getInstance("GBP"));

        assertThat(error.messageCode()).isEqualTo("error.currency.mismatch");
        assertThat(error.messageArguments()).containsExactly("EUR", "GBP");
    }

    @Test
    @DisplayName("Número de cuenta repetido: código y el número")
    void duplicateAccountNumberCarriesTheNumber() {
        var error = new DuplicateAccountNumberException(ACCOUNT);

        assertThat(error.messageCode()).isEqualTo("error.account-number.duplicate");
        assertThat(error.messageArguments()).containsExactly("ES9121000418450200051332");
    }

    @Test
    @DisplayName("Cliente repetido: código y el documento")
    void duplicateCustomerCarriesTheDocument() {
        var error = new DuplicateCustomerException(new TaxId("12345678Z"));

        assertThat(error.messageCode()).isEqualTo("error.customer.duplicate");
        assertThat(error.messageArguments()).containsExactly("12345678Z");
    }

    @Test
    @DisplayName("Depósito inicial insuficiente: código, el depósito y el mínimo")
    void insufficientInitialDepositCarriesTheDepositAndTheMinimum() {
        var error = new InsufficientInitialDepositException(MonetaryAmount.euros("10.00"),
                MonetaryAmount.euros("50.00"));

        assertThat(error.messageCode()).isEqualTo("error.initial-deposit.insufficient");
        assertThat(error.messageArguments()).containsExactly("10.00 EUR", "50.00 EUR");
        assertThat(error).hasMessage("El depósito inicial de 10.00 EUR no alcanza el mínimo exigido de 50.00 EUR");
    }

    @Test
    @DisplayName("Transferencia a la misma cuenta: código y el número")
    void sameAccountTransferCarriesTheNumber() {
        var error = new SameAccountTransferException(ACCOUNT);

        assertThat(error.messageCode()).isEqualTo("error.transfer.same-account");
        assertThat(error.messageArguments()).containsExactly("ES9121000418450200051332");
    }

    @Test
    @DisplayName("Un dato null no impide crear el error (#224, revisión)")
    void aNullArgumentDoesNotPreventCreatingTheError() {
        var error = new InvalidValueException("error.test", "Valor {0}", (Object) null);

        assertThat(error.messageArguments()).containsExactly((Object) null);
        assertThat(error).hasMessage("Valor null");
    }

    @Test
    @DisplayName("Los datos de la excepción no se pueden cambiar")
    void theArgumentsCannotBeChanged() {
        var error = new SameAccountTransferException(ACCOUNT);

        assertThat(error.messageArguments()).isUnmodifiable();
    }
}
