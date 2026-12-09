package com.dawnrock.ddd.adapter.in.rest;

import java.math.BigDecimal;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/**
 * Cuerpo de {@code POST /api/accounts/{id}/deposits} y {@code /withdrawals}. Es un {@code record} por la
 * misma razón que {@link OpenAccountRequest}. Un importe no positivo es un error de validación (400), no
 * una regla de dominio. Admite de 0,005 (que se redondea a 0,01) a 999.999.999,99 (#108). {@code currency} es opcional
 * ({@code EUR} por defecto).
 *
 * @param amount   importe a ingresar o retirar, en la divisa indicada; de 0,005 a 999.999.999,99
 * @param currency divisa del importe; {@code EUR} si se omite
 */
public record MovementRequest(
        @NotNull(message = "{validation.amount.required}")
        @DecimalMin(value = "0.005", message = "{validation.amount.positive}")
        @DecimalMax(value = "999999999.99", message = "{validation.amount.max}")
        BigDecimal amount,

        @Pattern(regexp = "[A-Z]{3}", message = "{validation.currency.iso-format}")
        String currency) {
}
