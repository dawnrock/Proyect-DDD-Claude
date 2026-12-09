package com.dawnrock.ddd.application;

/**
 * Puerto de entrada de la revalorización de la posición en divisa (#261, R45, R46): el administrador, desde la web o
 * REST, y la tarea diaria, con {@link Caller#system()}. Contrato: {@code docs/contracts/fx-position-revaluation.md}.
 */
public interface RevaluationCommands {

    /**
     * Revaloriza la posición en cada divisa al tipo del día: un asiento por divisa con diferencia, como mucho uno por
     * divisa y fecha del tipo. Pide antes todos los tipos: si el proveedor no puede responder, no asienta nada. Una
     * divisa cuyo par no publica el proveedor queda como {@code NO_RATE} y las demás se asientan.
     *
     * @param caller quien pide la revalorización
     * @return qué ha pasado con cada divisa de la posición, por código de divisa
     * @throws ForbiddenOperationException si quien lo pide no es administrador
     * @throws com.dawnrock.ddd.domain.model.ExchangeRateUnavailableException si el proveedor no puede responder
     */
    RevaluationResult revalue(Caller caller);
}
