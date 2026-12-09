package com.dawnrock.ddd.domain.model;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Evento de dominio: el titular de una cuenta ha cambiado de segmento, por alcanzar el patrimonio mínimo (pasa a alto
 * patrimonio) o por una revisión que no le permite conservarlo (vuelve a minorista).
 *
 * @param accountId  cuenta del titular
 * @param holderName nombre del titular
 * @param segment    segmento nuevo del titular
 * @param occurredOn instante del cambio
 */
public record CustomerSegmentChanged(UUID accountId, String holderName, CustomerSegment segment, Instant occurredOn)
        implements DomainEvent {

    /** Valida que todos los componentes estén presentes. */
    public CustomerSegmentChanged {
        Objects.requireNonNull(accountId, "La cuenta del evento es obligatoria");
        Objects.requireNonNull(holderName, "El titular del evento es obligatorio");
        Objects.requireNonNull(segment, "El segmento del evento es obligatorio");
        Objects.requireNonNull(occurredOn, "El instante del evento es obligatorio");
    }
}
