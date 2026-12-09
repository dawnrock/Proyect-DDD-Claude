package com.dawnrock.ddd.application;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Un asiento manual o una anulación, tal como lo ven los adaptadores de entrada (#260).
 *
 * @param id         id del asiento
 * @param kind       {@code MANUAL} o {@code REVERSAL}
 * @param bookedAt   cuándo se asentó
 * @param postedBy   usuario del administrador que lo asentó
 * @param reason     por qué se asentó
 * @param lines      sus líneas, en el orden en que se asentaron
 * @param reverses   en una anulación, el id del asiento manual que anula; vacío en un asiento manual
 * @param reversedBy en un asiento manual anulado, el id de su anulación; vacío si no está anulado y en una anulación
 */
public record ManualEntrySummary(UUID id, String kind, Instant bookedAt, String postedBy, String reason,
                                 List<ManualLineSummary> lines, Optional<UUID> reverses, Optional<UUID> reversedBy) {

    /**
     * Valida que los campos obligatorios estén presentes y copia la lista de líneas.
     */
    public ManualEntrySummary {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(bookedAt, "bookedAt");
        Objects.requireNonNull(postedBy, "postedBy");
        Objects.requireNonNull(reason, "reason");
        lines = List.copyOf(Objects.requireNonNull(lines, "lines"));
        Objects.requireNonNull(reverses, "reverses");
        Objects.requireNonNull(reversedBy, "reversedBy");
    }

    /**
     * Si la web le ofrece «Anular»: un asiento manual que no está anulado (R44).
     *
     * @return {@code true} si el asiento es manual y todavía no tiene anulación
     */
    public boolean reversible() {
        return "MANUAL".equals(kind) && reversedBy.isEmpty();
    }
}
