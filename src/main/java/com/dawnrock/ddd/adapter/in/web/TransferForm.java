package com.dawnrock.ddd.adapter.in.web;

import java.math.BigDecimal;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import lombok.Getter;
import lombok.Setter;

/**
 * Formulario de transferencia. Aplica la misma validación que {@code TransferRequest} (REST), según
 * "Shared presentation validation" de {@code docs/contracts/money-transfers.md}; la cuenta de origen es el
 * {@code {id}} de la ruta y la de destino se escribe como IBAN ({@code docs/contracts/login-roles.md}): así nadie ve
 * la lista de cuentas de los demás.
 */
@Getter
@Setter
public class TransferForm {

    @NotBlank(message = "{validation.target-account-number.missing}")
    @Pattern(regexp = "^ *[Ee][Ss]( *\\d){22} *$",
            message = "{validation.target-account-number.format}")
    private String targetAccountNumber;

    @NotNull(message = "{validation.amount.required}")
    @DecimalMin(value = "0.005", message = "{validation.amount.positive}")
    @DecimalMax(value = "999999999.99", message = "{validation.amount.max}")
    private BigDecimal amount;

    @Pattern(regexp = "[A-Z]{3}", message = "{validation.currency.format}")
    private String currency = "EUR";

    /**
     * Una divisa vacía cuenta como ausente: se aplica el euro por defecto.
     *
     * @param currency divisa de la transferencia, de tres letras mayúsculas, o vacía
     */
    public void setCurrency(String currency) {
        this.currency = (currency == null || currency.isBlank()) ? "EUR" : currency;
    }
}
