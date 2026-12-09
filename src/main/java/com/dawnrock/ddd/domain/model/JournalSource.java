package com.dawnrock.ddd.domain.model;

import java.util.Objects;
import java.util.UUID;

/**
 * De qué viene un asiento: la clase de suceso y el id del movimiento o de la cotización. Es único en el libro: un
 * suceso se asienta una sola vez aunque el outbox lo entregue dos (#259).
 *
 * @param kind clase de suceso asentado
 * @param id   id del movimiento (ingreso y retirada), de la cotización (cambio de divisa), del propio asiento (manual)
 *             o del asiento anulado (anulación), de la divisa y la fecha del tipo (revalorización)
 */
public record JournalSource(Kind kind, UUID id) {

    /** Clases de suceso que se asientan. */
    public enum Kind {
        /** Ingreso de dinero en una cuenta. */
        DEPOSIT,
        /** Retirada de dinero de una cuenta. */
        WITHDRAWAL,
        /** Cambio de divisa: una cotización canjeada. */
        CURRENCY_EXCHANGE,
        /** Asiento manual del administrador (#260): su id es el del propio asiento. */
        MANUAL,
        /** Anulación de un asiento manual (#260): su id es el del asiento anulado, así la fuente única impide anularlo dos veces. */
        REVERSAL,
        /**
         * Revalorización de la posición en una divisa (#261, R45): su id sale de la divisa y de la fecha del tipo
         * ({@link Revaluation#source()}), así la fuente única impide revalorizar dos veces con el tipo de un mismo día (R46).
         */
        REVALUATION;

        /**
         * Si lo asienta el administrador (asiento manual o anulación) y no un suceso del banco.
         *
         * @return {@code true} si la clase es {@code MANUAL} o {@code REVERSAL}
         */
        public boolean isPostedByAdministrator() {
            return this == MANUAL || this == REVERSAL;
        }
    }

    /** Comprueba que el asiento tiene clase de suceso e id. */
    public JournalSource {
        Objects.requireNonNull(kind, "La clase de suceso del asiento es obligatoria");
        Objects.requireNonNull(id, "El id del suceso del asiento es obligatorio");
    }
}
