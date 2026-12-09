package com.dawnrock.ddd.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Lo que una pasada de revalorización ha hecho con una divisa (#261).
 *
 * @param currency   divisa (ISO 4217)
 * @param rate       tipo del día: euros por unidad de esa divisa; vacío si el proveedor no publica el par
 * @param rateDate   fecha del tipo; vacía si el proveedor no publica el par
 * @param difference en euros: lo asentado en esta pasada, positivo si es una ganancia y negativo si es una pérdida; cero
 *                   salvo en {@code BOOKED}
 * @param status     {@code BOOKED} (asentada la diferencia), {@code UNCHANGED} (sin diferencia: no se asienta nada),
 *                   {@code ALREADY_REVALUED} (ya revalorizada con el tipo de esa fecha) o {@code NO_RATE} (el proveedor
 *                   no publica el par)
 */
public record CurrencyRevaluation(String currency, Optional<BigDecimal> rate, Optional<LocalDate> rateDate,
                                  BigDecimal difference, String status) {

    /** Se ha asentado la diferencia. */
    public static final String BOOKED = "BOOKED";
    /** Sin diferencia: no se asienta nada. */
    public static final String UNCHANGED = "UNCHANGED";
    /** Ya estaba revalorizada con el tipo de esa fecha. */
    public static final String ALREADY_REVALUED = "ALREADY_REVALUED";
    /** El proveedor no publica el par. */
    public static final String NO_RATE = "NO_RATE";

    /** Los estados posibles, en el orden en que se documentan. */
    public static final List<String> STATUSES = List.of(BOOKED, UNCHANGED, ALREADY_REVALUED, NO_RATE);

    /**
     * Valida que los componentes no sean nulos.
     *
     * @param currency   divisa (ISO 4217)
     * @param rate       tipo del día; vacío si el proveedor no publica el par
     * @param rateDate   fecha del tipo; vacía si el proveedor no publica el par
     * @param difference diferencia asentada en esta pasada, en euros
     * @param status     estado de la revalorización
     */
    public CurrencyRevaluation {
        Objects.requireNonNull(currency, "currency");
        Objects.requireNonNull(rate, "rate");
        Objects.requireNonNull(rateDate, "rateDate");
        Objects.requireNonNull(difference, "difference");
        Objects.requireNonNull(status, "status");
    }
}
