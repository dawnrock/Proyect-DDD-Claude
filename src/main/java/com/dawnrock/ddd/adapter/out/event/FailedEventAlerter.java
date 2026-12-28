package com.dawnrock.ddd.adapter.out.event;

import java.time.Clock;
import java.time.Instant;

import org.springframework.stereotype.Component;

import com.dawnrock.ddd.application.DeliveryAlerts;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Decide cuándo avisar de los eventos que agotaron sus intentos (#298): como mucho una vez por pasada del relé y sin
 * repetirse durante {@code alertSilence}, para que una caída no llene el chat. Lo que falla durante el silencio se avisa
 * al terminar este. Vive en memoria: tras un reinicio, lo que no se llegó a avisar se sigue viendo en el libro mayor.
 *
 * <p>Solo lo usa {@link OutboxRelay}, dentro de su cerrojo.
 */
@Slf4j
@Component
@RequiredArgsConstructor
class FailedEventAlerter {

    private final OutboxEventJpaRepository repository;
    private final DeliveryAlerts alerts;
    private final OutboxProperties properties;
    private final Clock clock;

    private boolean unannounced;
    private Instant silentUntil = Instant.MIN;

    /** Un evento acaba de agotar sus intentos: hay algo que avisar. */
    void eventGivenUp() {
        unannounced = true;
    }

    /**
     * Al final de cada pasada, avisa si hay algo sin avisar y no dura el silencio del aviso anterior. Un aviso que falla no
     * afecta a la entrega de los eventos.
     */
    void announce() {
        Instant now = clock.instant();
        if (!unannounced || now.isBefore(silentUntil)) {
            return;
        }
        long failed = repository.countByPublishedAtIsNullAndFailedAtIsNotNull();
        unannounced = false;
        if (failed == 0) {
            return;
        }
        silentUntil = now.plus(properties.alertSilence());
        try {
            alerts.undelivered(failed);
        } catch (RuntimeException e) {
            log.warn("No se pudo avisar de los eventos sin entregar: {}", e.getClass().getSimpleName());
        }
    }
}
