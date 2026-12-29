package com.dawnrock.ddd.adapter.in.web;

import java.math.BigDecimal;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import lombok.Getter;
import lombok.Setter;

/**
 * Formulario de «Abrir otra cuenta» de un cliente: solo el depósito (y la divisa). El titular sale del cliente que lo
 * pide. Misma validación que {@code OpenAnotherAccountCommand}, según "Shared input-adapter validation" de
 * {@code docs/contracts/customer-sign-up.md}.
 */
@Getter
@Setter
public class AnotherAccountForm {

    @NotNull(message = "{validation.initial-deposit.required}")
    @DecimalMin(value = "0.005", message = "{validation.initial-deposit.positive}")
    @DecimalMax(value = "999999999.99", message = "{validation.initial-deposit.max}")
    private BigDecimal initialDeposit;

    @Pattern(regexp = "[A-Z]{3}", message = "{validation.currency.format}")
    private String currency = "EUR";
}
