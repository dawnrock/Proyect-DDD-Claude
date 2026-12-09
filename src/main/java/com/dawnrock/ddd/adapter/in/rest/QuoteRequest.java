package com.dawnrock.ddd.adapter.in.rest;

import java.math.BigDecimal;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/**
 * Cuerpo de {@code POST /api/accounts/{id}/currency-quotes} (esquema {@code QuoteRequest} del OpenAPI, #257): el importe
 * que se entrega, en la divisa de origen. A diferencia de {@link MovementRequest}, la divisa es obligatoria: no hay
 * divisa por defecto. Que sea la de la cuenta, o un par que el proveedor no publica, lo decide el dominio (422).
 *
 * @param amount   importe que se entrega, en la divisa de origen
 * @param currency divisa de origen del importe (ISO 4217); obligatoria, sin valor por defecto
 */
public record QuoteRequest(
        @NotNull(message = "{validation.amount.required}")
        @DecimalMin(value = "0.005", message = "{validation.amount.positive}")
        @DecimalMax(value = "999999999.99", message = "{validation.amount.max}")
        BigDecimal amount,

        @NotNull(message = "{validation.required}")
        @Pattern(regexp = "[A-Z]{3}", message = "{validation.currency.iso-format}")
        String currency) {
}
