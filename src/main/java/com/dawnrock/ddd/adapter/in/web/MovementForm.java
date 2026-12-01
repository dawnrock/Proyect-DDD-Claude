package com.dawnrock.ddd.adapter.in.web;

import java.math.BigDecimal;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;

import lombok.Getter;
import lombok.Setter;

/**
 * Formulario de ingreso o retirada. Aplica la misma validación que {@code MovementRequest} (REST), según
 * "Shared presentation validation" de {@code docs/contracts/deposits-withdrawals.md}: un importe no positivo
 * es un error de campo, no del dominio.
 */
@Getter
@Setter
public class MovementForm {

    @NotNull(message = "{validation.amount.required}")
    @Positive(message = "{validation.amount.positive}")
    private BigDecimal amount;

    @Pattern(regexp = "[A-Z]{3}", message = "{validation.currency.format}")
    private String currency = "EUR";
}
