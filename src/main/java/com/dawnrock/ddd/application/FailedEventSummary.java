package com.dawnrock.ddd.application;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Un evento sin entregar, tal como lo ven los adaptadores de entrada (#298). No lleva la causa del fallo: es un mensaje
 * interno, que se queda en el log y en la base de datos.
 *
 * @param type          nombre lógico del evento, por ejemplo {@code MoneyDeposited}
 * @param accountId     cuenta en la que ocurrió
 * @param occurredOn    cuándo ocurrió
 * @param nextAttemptAt cuándo se volverá a intentar; vacío si agotó sus intentos
 */
public record FailedEventSummary(String type, UUID accountId, Instant occurredOn, Optional<Instant> nextAttemptAt) {

    /** Valida que los componentes no sean nulos. */
    public FailedEventSummary {
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(accountId, "accountId");
        Objects.requireNonNull(occurredOn, "occurredOn");
        Objects.requireNonNull(nextAttemptAt, "nextAttemptAt");
    }
}
