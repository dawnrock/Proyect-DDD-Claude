package com.dawnrock.ddd.adapter.out.event;

import java.time.Clock;
import java.util.List;
import java.util.concurrent.locks.ReentrantLock;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Limit;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import com.dawnrock.ddd.domain.model.DomainEvent;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Relé del outbox de eventos (#165, ADR 0021): cada pocos segundos lee los eventos pendientes en el orden en que se
 * guardaron y los entrega a los consumidores ({@code @EventListener} de {@code application.listener}) por los eventos
 * de Spring. Cada evento se entrega y se marca en su propia transacción: si un consumidor falla, se cuenta el intento,
 * el resto sigue y ese evento espera cada vez más antes del siguiente ({@code retryDelays}, #298), hasta agotarlos.
 * Entrega al menos una vez: si el proceso cae entre la entrega y la marca, o si un consumidor falla después de que otro ya lo recibiera, el
 * evento se entrega otra vez.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@EnableConfigurationProperties(OutboxProperties.class)
public class OutboxRelay {

    private final OutboxEventJpaRepository repository;
    private final DomainEventTypes types;
    private final ApplicationEventPublisher spring;
    private final OutboxProperties properties;
    private final Clock clock;
    private final TransactionTemplate transactions;
    private final FailedEventAlerter alerter;

    /** Una sola pasada a la vez, también si un test la llama mientras corre la programada. */
    private final ReentrantLock lock = new ReentrantLock();

    /** La primera pasada espera también un intervalo: con un intervalo largo (tests) el relé no corre al arrancar. */
    @Scheduled(fixedDelayString = "${app.events.outbox.relay-interval:2s}",
            initialDelayString = "${app.events.outbox.relay-interval:2s}")
    public void relayPending() {
        lock.lock();
        try {
            List<Long> pending = transactions.execute(status -> repository
                    .findDue(clock.instant(), Limit.of(properties.batchSize()))
                    .stream()
                    .map(row -> row.id)
                    .toList());
            if (pending != null) {
                pending.forEach(this::deliver);
            }
            alerter.announce();
        } finally {
            lock.unlock();
        }
    }

    /**
     * Cada día borra los eventos publicados hace más de la retención (7 días por defecto). Los fallidos se quedan para
     * poder revisarlos.
     */
    @Scheduled(cron = "${app.events.outbox.clean-up-cron:0 30 3 * * *}")
    public void cleanUp() {
        Long deleted = transactions.execute(status ->
                repository.deleteByPublishedAtBefore(clock.instant().minus(properties.retention())));
        log.info("Outbox · limpieza: {} eventos publicados borrados", deleted);
    }

    /**
     * Entrega el evento y lo marca como publicado en una transacción. Si algo falla, también al confirmarla (un consumidor
     * que se une a ella y la marca para deshacer), esa transacción se deshace entera y el intento se anota en otra: así
     * cuenta como los demás y no bloquea a los eventos siguientes.
     */
    private void deliver(Long id) {
        try {
            transactions.executeWithoutResult(status -> repository.findById(id).ifPresent(row -> {
                spring.publishEvent(types.fromJson(row.eventType, row.payload));
                row.markPublished(clock.instant());
            }));
        } catch (RuntimeException e) {
            recordFailure(id, e);
        }
    }

    private void recordFailure(Long id, RuntimeException failure) {
        transactions.executeWithoutResult(status -> repository.findLockedById(id).ifPresent(row -> {
            row.recordFailedAttempt(failure.toString(), properties.retryDelays(), clock.instant());
            if (row.failedAt != null) {
                alerter.eventGivenUp();
                log.error("Outbox · el evento {} {} falla tras {} intentos y no se reintentará: {}", row.id,
                        row.eventType, row.attempts, failure.toString());
            } else {
                log.warn("Outbox · el evento {} {} ha fallado (intento {}), se reintentará a las {}: {}", row.id,
                        row.eventType, row.attempts, row.nextAttemptAt, failure.toString());
            }
        }));
    }
}
