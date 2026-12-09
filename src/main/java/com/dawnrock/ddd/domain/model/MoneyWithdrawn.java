package com.dawnrock.ddd.domain.model;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Se ha retirado dinero de la cuenta: la retirada se ha aprobado.
 *
 * @param accountId     cuenta de la que se retira
 * @param transactionId movimiento de la retirada
 * @param amount        importe retirado
 * @param occurredOn    instante de la retirada
 */
public record MoneyWithdrawn(UUID accountId, UUID transactionId, MonetaryAmount amount, Instant occurredOn)
        implements DomainEvent {

    /** Comprueba que la retirada tiene todos sus componentes. */
    public MoneyWithdrawn {
        Objects.requireNonNull(accountId, "La cuenta del evento es obligatoria");
        Objects.requireNonNull(transactionId, "El movimiento del evento es obligatorio");
        Objects.requireNonNull(amount, "El importe del evento es obligatorio");
        Objects.requireNonNull(occurredOn, "El instante del evento es obligatorio");
    }
}
