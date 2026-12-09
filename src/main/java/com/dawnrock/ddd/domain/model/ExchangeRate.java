package com.dawnrock.ddd.domain.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Currency;
import java.util.Objects;

/**
 * Tipo de cambio entre dos divisas en un día (#257): cuántas unidades de {@code to} vale una unidad de {@code from}.
 * Es un objeto de valor. R33: el tipo es positivo y solo convierte importes de su divisa de origen.
 *
 * @param from divisa de origen
 * @param to   divisa de destino
 * @param rate unidades de {@code to} por unidad de {@code from}; mayor que cero y con 12 decimales como mucho (los demás
 *             se redondean)
 * @param date día al que corresponde el tipo (los del BCE son diarios)
 */
public record ExchangeRate(Currency from, Currency to, BigDecimal rate, LocalDate date) {

    /** Decimales máximos de un tipo de cambio: los demás se redondean con HALF_EVEN. */
    public static final int MAX_RATE_DIGITS = 12;

    /** Valida los datos del tipo y reduce sus decimales a {@code MAX_RATE_DIGITS} como mucho (R33). */
    public ExchangeRate {
        Objects.requireNonNull(from, "La divisa de origen es obligatoria");
        Objects.requireNonNull(to, "La divisa de destino es obligatoria");
        Objects.requireNonNull(rate, "El tipo de cambio es obligatorio");
        Objects.requireNonNull(date, "La fecha del tipo de cambio es obligatoria");
        if (from.equals(to)) {
            throw new IllegalArgumentException("Un tipo de cambio es entre dos divisas distintas: " + from);
        }
        if (rate.signum() <= 0) {
            throw new IllegalArgumentException("El tipo de cambio debe ser positivo: " + rate);
        }
        // Lo que cabe en numeric(24, 12): así una cotización guardada se reconstruye igual que se emitió
        if (rate.scale() > MAX_RATE_DIGITS) {
            rate = rate.setScale(MAX_RATE_DIGITS, RoundingMode.HALF_EVEN);
        }
    }

    /**
     * Convierte un importe en la divisa de origen a la de destino, redondeado (HALF_UP) a los decimales de esta (R12).
     *
     * @param amount importe en la divisa de origen
     * @return el importe en la divisa de destino, redondeado a sus decimales
     * @throws CurrencyMismatchException si el importe no está en la divisa de origen (R33)
     */
    public MonetaryAmount convert(MonetaryAmount amount) {
        Objects.requireNonNull(amount, "El importe a convertir es obligatorio");
        if (!from.equals(amount.currency())) {
            throw new CurrencyMismatchException(from, amount.currency());
        }
        return new MonetaryAmount(amount.amount().multiply(rate), to);
    }
}
