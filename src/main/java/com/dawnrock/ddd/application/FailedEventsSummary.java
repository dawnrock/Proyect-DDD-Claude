package com.dawnrock.ddd.application;

import java.util.List;
import java.util.Objects;

/**
 * Los eventos sin entregar (#298): cuántos hay y los más recientes.
 *
 * @param failed   eventos que agotaron sus intentos: nadie los entregará si no se reintentan a mano
 * @param retrying eventos que han fallado alguna vez y esperan al siguiente intento
 * @param latest   los más recientes de los dos grupos, hasta {@link #MAX_LATEST}, del más nuevo al más antiguo
 */
public record FailedEventsSummary(long failed, long retrying, List<FailedEventSummary> latest) {

    /** Cuántos eventos se detallan como mucho. */
    public static final int MAX_LATEST = 20;

    /** Copia la lista de eventos. */
    public FailedEventsSummary {
        latest = List.copyOf(Objects.requireNonNull(latest, "latest"));
    }

    /**
     * Si no hay ningún evento sin entregar.
     *
     * @return {@code true} si no hay ninguno fallido ni esperando a otro intento
     */
    public boolean none() {
        return failed == 0 && retrying == 0;
    }
}
