package com.dawnrock.ddd.domain.model;

import java.util.Objects;
import java.util.UUID;

/**
 * De qué viene un asiento: la clase de suceso y el id del movimiento o de la cotización. Es único en el libro: un
 * suceso se asienta una sola vez aunque el outbox lo entregue dos (#259).
 *
 * @param kind clase de suceso asentado
 * @param id   id del movimiento (ingreso y retirada), de la cotización (cambio de divisa), del propio asiento (manual)
 *             o del asiento anulado (anulación)
 */
public record JournalSource(Kind kind, UUID id) {

    /** Clases de suceso que se asientan. */
    public enum Kind {
        DEPOSIT,
        WITHDRAWAL,
        CURRENCY_EXCHANGE,
        /** Asiento manual del administrador (#260): su id es el del propio asiento. */
        MANUAL,
        /** Anulación de un asiento manual (#260): su id es el del asiento anulado, así la fuente única impide anularlo dos veces. */
        REVERSAL;

        /** Si lo asienta el administrador (asiento manual o anulación) y no un suceso del banco. */
        public boolean isPostedByAdministrator() {
            return this == MANUAL || this == REVERSAL;
        }
    }

    public JournalSource {
        Objects.requireNonNull(kind, "La clase de suceso del asiento es obligatoria");
        Objects.requireNonNull(id, "El id del suceso del asiento es obligatorio");
    }
}
