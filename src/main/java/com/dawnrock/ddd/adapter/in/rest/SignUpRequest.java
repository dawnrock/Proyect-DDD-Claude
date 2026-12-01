package com.dawnrock.ddd.adapter.in.rest;

import java.math.BigDecimal;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import com.dawnrock.ddd.application.OpenAccountCommand;
import com.dawnrock.ddd.application.SignUpCommand;
import com.dawnrock.ddd.adapter.in.CustomerRegistration;

/**
 * Cuerpo de {@code POST /api/customers}, con las restricciones de Bean Validation en sus componentes. Aplica la
 * validación compartida con el formulario web del alta
 * ("Shared input-adapter validation" del contrato). La letra de control del documento no se comprueba aquí: la comprueba
 * el dominio y responde 400. {@code currency} es opcional ({@code EUR}).
 */
public record SignUpRequest(
        @NotBlank(message = "{validation.full-name.required}")
        String fullName,

        @NotBlank(message = "{validation.tax-id.required}")
        @Pattern(regexp = OpenAccountCommand.TAX_ID_PATTERN, message = "{" + OpenAccountCommand.TAX_ID_CODE + "}")
        String taxId,

        @NotBlank(message = "{validation.email.required}")
        @Pattern(regexp = SignUpCommand.EMAIL_PATTERN, message = "{validation.email.format}")
        String email,

        @NotBlank(message = "{validation.username.required}")
        @Pattern(regexp = OpenAccountCommand.USERNAME_PATTERN,
                message = "{" + OpenAccountCommand.USERNAME_CODE + "}")
        String username,

        @NotBlank(message = "{validation.password.required}")
        @Size(min = CustomerRegistration.MINIMUM_PASSWORD_LENGTH,
                message = "{validation.password.min-length}")
        String password,

        @NotNull(message = "{validation.initial-deposit.required}")
        @DecimalMin(value = "0.005", message = "{validation.initial-deposit.positive}")
        @DecimalMax(value = "999999999.99", message = "{validation.initial-deposit.max}")
        BigDecimal initialDeposit,

        @Pattern(regexp = "[A-Z]{3}", message = "{validation.currency.iso-format}")
        String currency) {
}
