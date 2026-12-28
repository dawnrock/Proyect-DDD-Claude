package com.dawnrock.ddd.application;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Un evento sin entregar, como lo da el puerto de salida {@link FailedEvents} (#298). Es una interfaz porque los
 * adaptadores de salida solo conocen de {@code application} sus puertos.
 */
public interface FailedEvent {

    /**
     * El nombre lógico del evento.
     *
     * @return el nombre, por ejemplo {@code MoneyDeposited}
     */
    String type();

    /**
     * La cuenta en la que ocurrió.
     *
     * @return el id de la cuenta
     */
    UUID accountId();

    /**
     * Cuándo ocurrió.
     *
     * @return la fecha del suceso, no la del fallo
     */
    Instant occurredOn();

    /**
     * Cuándo se volverá a intentar.
     *
     * @return la fecha del siguiente intento; vacía si agotó sus intentos
     */
    Optional<Instant> nextAttemptAt();
}
