package com.dawnrock.ddd.adapter.out.event;

import java.time.Duration;
import java.util.List;
import java.util.Objects;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuración del outbox de eventos (#165, ADR 0021). El intervalo del relé ({@code app.events.outbox.relay-interval},
 * 2 s por defecto) lo lee directamente su {@code @Scheduled}.
 *
 * @param batchSize   eventos pendientes que el relé entrega en cada pasada (100 por defecto)
 * @param retryDelays espera tras cada fallo antes del siguiente intento (10 s, 1 min, 5 min y 30 min por defecto): hay un
 *                    intento más que esperas, y después el evento se da por fallido
 * @param retention   tiempo que se guardan los eventos ya publicados antes de borrarlos (7 días por defecto)
 * @param alertSilence tiempo mínimo entre dos avisos de eventos sin entregar (10 minutos por defecto, #298)
 */
@ConfigurationProperties(prefix = "app.events.outbox")
record OutboxProperties(Integer batchSize, List<Duration> retryDelays, Duration retention,
                        Duration alertSilence) {

    static final int DEFAULT_BATCH_SIZE = 100;
    static final List<Duration> DEFAULT_RETRY_DELAYS = List.of(Duration.ofSeconds(10), Duration.ofMinutes(1),
            Duration.ofMinutes(5), Duration.ofMinutes(30));
    static final Duration DEFAULT_RETENTION = Duration.ofDays(7);
    static final Duration DEFAULT_ALERT_SILENCE = Duration.ofMinutes(10);

    OutboxProperties {
        batchSize = Objects.requireNonNullElse(batchSize, DEFAULT_BATCH_SIZE);
        retryDelays = List.copyOf(Objects.requireNonNullElse(retryDelays, DEFAULT_RETRY_DELAYS));
        retention = Objects.requireNonNullElse(retention, DEFAULT_RETENTION);
        alertSilence = Objects.requireNonNullElse(alertSilence, DEFAULT_ALERT_SILENCE);
        if (batchSize < 1 || retention.isNegative() || retention.isZero() || alertSilence.isNegative()) {
            throw new IllegalStateException("La configuración del outbox de eventos debe ser positiva");
        }
        if (retryDelays.stream().anyMatch(Duration::isNegative)) {
            throw new IllegalStateException("Las esperas entre intentos del outbox de eventos no pueden ser negativas");
        }
    }
}
