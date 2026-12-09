package com.dawnrock.ddd.application;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * Orden de un cliente con sesión de abrir otra cuenta a su nombre: solo indica el depósito. El titular (nombre y NIF)
 * sale del cliente que lo pide. Contrato: {@code docs/contracts/customer-sign-up.md}.
 *
 * @param initialDeposit depósito inicial con el que se abre la cuenta, en la divisa indicada
 * @param currency       código ISO 4217 ({@code EUR} si es {@code null})
 */
public record OpenAnotherAccountCommand(BigDecimal initialDeposit, String currency) {

    /**
     * Valida el depósito y la divisa al construirse, y pone euros si la divisa es {@code null}.
     */
    public OpenAnotherAccountCommand {
        Objects.requireNonNull(initialDeposit, "initialDeposit");
        currency = Objects.requireNonNullElse(currency, CommandValidation.DEFAULT_CURRENCY);
        CommandValidation.requireIsoCurrency(currency);
        CommandValidation.requireValidInitialDeposit(initialDeposit, currency);
    }

    /**
     * La orden en euros.
     *
     * @param initialDeposit depósito inicial, en euros
     * @return la orden de apertura de otra cuenta en euros
     */
    public static OpenAnotherAccountCommand of(BigDecimal initialDeposit) {
        return new OpenAnotherAccountCommand(initialDeposit, null);
    }
}
