package com.dawnrock.ddd.domain.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Objects;

/**
 * El cambio de divisa de un ingreso convertido (#257, R37): el importe que entregó el cliente, el tipo aplicado (con el
 * margen del banco ya descontado) y el importe que se ingresa en la divisa de la cuenta. Es un objeto de valor; lo
 * produce {@link CurrencyQuote#redeem} y lo guarda el movimiento.
 *
 * @param original    importe entregado, en la divisa de origen
 * @param appliedRate unidades de la divisa de la cuenta por unidad de la de origen
 * @param converted   importe ingresado, en la divisa de la cuenta: {@code original × appliedRate}, redondeado (R12)
 */
public record CurrencyConversion(MonetaryAmount original, BigDecimal appliedRate, MonetaryAmount converted) {

    /** Comprueba que hay componentes y que el importe convertido es el original por el tipo aplicado (R12). */
    public CurrencyConversion {
        Objects.requireNonNull(original, "El importe original es obligatorio");
        Objects.requireNonNull(appliedRate, "El tipo aplicado es obligatorio");
        Objects.requireNonNull(converted, "El importe convertido es obligatorio");
        MonetaryAmount expected = new ExchangeRate(original.currency(), converted.currency(), appliedRate,
                LocalDate.EPOCH).convert(original);
        if (!expected.equals(converted)) {
            throw new IllegalArgumentException(
                    "El importe convertido %s no es %s por el tipo %s".formatted(converted, original, appliedRate));
        }
    }
}
