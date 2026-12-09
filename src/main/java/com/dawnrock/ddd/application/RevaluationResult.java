package com.dawnrock.ddd.application;

import java.util.List;
import java.util.Objects;

/**
 * Qué ha hecho una pasada de revalorización de la posición en divisa (#261), tal como lo ven los adaptadores de entrada.
 *
 * @param currencies una fila por divisa extranjera con posición, ordenadas por código; vacía si el banco no tiene
 *                   posición en ninguna divisa
 */
public record RevaluationResult(List<CurrencyRevaluation> currencies) {

    /** Copia la lista de divisas, que no puede ser nula, para que no cambie después de construir el resultado. */
    public RevaluationResult {
        currencies = List.copyOf(Objects.requireNonNull(currencies, "currencies"));
    }

    /**
     * Cuántas divisas han quedado revalorizadas con un asiento en esta pasada ({@code BOOKED}).
     *
     * @return número de divisas con estado {@code BOOKED}
     */
    public long booked() {
        return currencies.stream().filter(currency -> CurrencyRevaluation.BOOKED.equals(currency.status())).count();
    }
}
