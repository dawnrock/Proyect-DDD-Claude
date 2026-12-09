package com.dawnrock.ddd.adapter.in.rest;

import java.math.BigDecimal;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import com.dawnrock.ddd.application.OpenAccountCommand;
import com.dawnrock.ddd.application.SignUpCommand;

/**
 * Cuerpo de {@code POST /api/accounts}, con las restricciones de Bean Validation en sus componentes. Aplica la misma
 * validación que el formulario web ("Shared presentation validation" del contrato {@code docs/contracts/account-factory.md}), de modo
 * que lo que acepta nunca hace que el dominio lance {@code IllegalArgumentException}.
 *
 * <p>No lleva IBAN ni segmento: el IBAN lo genera la factoría y el segmento lo deciden los ingresos verificados del
 * titular. El titular se identifica por su documento ({@code holderTaxId}); para un cliente nuevo hacen falta nombre,
 * correo y usuario, y para uno existente van en blanco o coinciden con los suyos (contrato
 * {@code docs/contracts/customer-sign-up.md}). {@code currency} es opcional ({@code EUR}).
 *
 * @param holderTaxId    documento del titular, con el que se identifica a un cliente
 * @param holderName     nombre del titular; obligatorio solo para un cliente nuevo
 * @param holderEmail    correo del titular; puede ir en blanco
 * @param initialDeposit ingreso inicial con el que se abre la cuenta
 * @param currency       divisa de la cuenta; {@code EUR} si se omite
 * @param ownerUsername  usuario del cliente que verá y operará la cuenta; obligatorio solo para un cliente nuevo
 */
public record OpenAccountRequest(
        @NotBlank(message = "{validation.holder-tax-id.required}")
        @Pattern(regexp = OpenAccountCommand.TAX_ID_PATTERN, message = "{" + OpenAccountCommand.TAX_ID_CODE + "}")
        String holderTaxId,

        /** Obligatorio solo para un cliente nuevo; para uno existente, en blanco o igual al suyo. */
        String holderName,

        @Pattern(regexp = "^$|" + SignUpCommand.EMAIL_PATTERN, message = "{validation.email.format}")
        String holderEmail,

        @NotNull(message = "{validation.initial-deposit.required}")
        @DecimalMin(value = "0.005", message = "{validation.initial-deposit.positive}")
        @DecimalMax(value = "999999999.99", message = "{validation.initial-deposit.max}")
        BigDecimal initialDeposit,

        @Pattern(regexp = "[A-Z]{3}", message = "{validation.currency.iso-format}")
        String currency,

        /** Usuario (cliente) que verá y operará la cuenta; obligatorio solo para un cliente nuevo. */
        @Pattern(regexp = "^$|" + OpenAccountCommand.USERNAME_PATTERN,
                message = "{" + OpenAccountCommand.USERNAME_CODE + "}")
        String ownerUsername) {
}
