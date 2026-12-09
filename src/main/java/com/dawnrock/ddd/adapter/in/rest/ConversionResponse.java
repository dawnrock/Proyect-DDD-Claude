package com.dawnrock.ddd.adapter.in.rest;

import java.math.BigDecimal;
import java.util.Objects;

import com.fasterxml.jackson.annotation.JsonPropertyOrder;

/**
 * El cambio de divisa de un ingreso convertido (esquema {@code Conversion} del OpenAPI, #257): importe y divisa que
 * entregó el cliente y tipo aplicado. Los campos van en orden alfabético, como el resto de respuestas.
 *
 * @param originalAmount   importe que entregó el cliente, en su divisa de origen
 * @param originalCurrency divisa de origen del importe
 * @param appliedRate      tipo aplicado al cliente
 */
@JsonPropertyOrder({"appliedRate", "originalAmount", "originalCurrency"})
public record ConversionResponse(BigDecimal originalAmount, String originalCurrency, BigDecimal appliedRate) {

    /**
     * Valida que ningún componente sea nulo.
     *
     * @param originalAmount   importe que entregó el cliente, en su divisa de origen
     * @param originalCurrency divisa de origen del importe
     * @param appliedRate      tipo aplicado al cliente
     */
    public ConversionResponse {
        Objects.requireNonNull(originalAmount, "originalAmount");
        Objects.requireNonNull(originalCurrency, "originalCurrency");
        Objects.requireNonNull(appliedRate, "appliedRate");
    }
}
