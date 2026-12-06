package com.dawnrock.ddd.domain.model;

import java.util.Objects;
import java.util.UUID;

/**
 * De qué viene un asiento: la clase de suceso y el id del movimiento o de la cotización. Es único en el libro: un
 * suceso se asienta una sola vez aunque el outbox lo entregue dos (#259).
 *
 * @param kind clase de suceso asentado
 * @param id   id del movimiento (ingreso y retirada) o de la cotización (cambio de divisa)
 */
public record JournalSource(Kind kind, UUID id) {

    /** Clases de suceso que se asientan. */
    public enum Kind {
        DEPOSIT,
        WITHDRAWAL,
        CURRENCY_EXCHANGE
    }

    public JournalSource {
        Objects.requireNonNull(kind, "La clase de suceso del asiento es obligatoria");
        Objects.requireNonNull(id, "El id del suceso del asiento es obligatorio");
    }
}
