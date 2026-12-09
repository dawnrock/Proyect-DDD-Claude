package com.dawnrock.ddd.domain.model;

import java.time.Instant;
import java.util.UUID;

/**
 * Algo relevante que ya ha ocurrido en una cuenta. Lo registra el agregado {@link CheckingAccount} al cambiar de estado
 * y lo publica la aplicación, después de guardarlo y en su misma unidad de trabajo, por el puerto
 * {@link DomainEventPublisher}. Inmutable.
 */
public interface DomainEvent {

    /**
     * Cuenta en la que ha ocurrido.
     *
     * @return identificador de la cuenta
     */
    UUID accountId();

    /**
     * Instante en que ocurrió.
     *
     * @return instante del suceso
     */
    Instant occurredOn();
}
