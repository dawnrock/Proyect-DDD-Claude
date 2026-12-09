package com.dawnrock.ddd.application;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * El cambio de divisa de un ingreso convertido (#257, R37), tal como lo ven los adaptadores de entrada.
 *
 * @param originalAmount   importe entregado, en la divisa de origen
 * @param originalCurrency divisa de origen (ISO 4217)
 * @param appliedRate      tipo aplicado (con el margen ya descontado)
 */
public record ConversionSummary(BigDecimal originalAmount, String originalCurrency, BigDecimal appliedRate) {

    /** Valida que todos los componentes estén presentes. */
    public ConversionSummary {
        Objects.requireNonNull(originalAmount, "originalAmount");
        Objects.requireNonNull(originalCurrency, "originalCurrency");
        Objects.requireNonNull(appliedRate, "appliedRate");
    }
}
