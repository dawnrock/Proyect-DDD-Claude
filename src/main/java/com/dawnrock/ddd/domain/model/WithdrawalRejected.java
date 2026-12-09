package com.dawnrock.ddd.domain.model;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Se ha rechazado una retirada porque dejaría la cuenta por debajo de lo permitido; el saldo no cambia.
 *
 * @param accountId     cuenta a la que se rechaza la retirada
 * @param transactionId movimiento rechazado
 * @param amount        importe que se intentó retirar
 * @param occurredOn    instante del rechazo
 */
public record WithdrawalRejected(UUID accountId, UUID transactionId, MonetaryAmount amount, Instant occurredOn)
        implements DomainEvent {

    /** Valida que el evento tenga todos sus datos. */
    public WithdrawalRejected {
        Objects.requireNonNull(accountId, "La cuenta del evento es obligatoria");
        Objects.requireNonNull(transactionId, "El movimiento del evento es obligatorio");
        Objects.requireNonNull(amount, "El importe del evento es obligatorio");
        Objects.requireNonNull(occurredOn, "El instante del evento es obligatorio");
    }
}
