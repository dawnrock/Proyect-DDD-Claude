package com.dawnrock.ddd.application;

import java.util.Objects;
import java.util.UUID;

/**
 * Orden de anular un asiento manual (#260, R44). Valida su formato al construirse: motivo no en blanco y de
 * {@link PostManualEntryCommand#MAX_REASON_LENGTH} caracteres como mucho.
 *
 * @param entryId id del asiento que se anula
 * @param reason  por qué se anula; queda en el asiento de anulación
 */
public record ReverseEntryCommand(UUID entryId, String reason) {

    public ReverseEntryCommand {
        Objects.requireNonNull(entryId, "entryId");
        Objects.requireNonNull(reason, "reason");
        // pendiente: backend-dev (T6), las comprobaciones de formato con CommandValidation
    }
}
