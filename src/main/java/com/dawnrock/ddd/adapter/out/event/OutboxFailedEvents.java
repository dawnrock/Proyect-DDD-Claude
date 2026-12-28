package com.dawnrock.ddd.adapter.out.event;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Component;

import com.dawnrock.ddd.application.FailedEvent;
import com.dawnrock.ddd.application.FailedEvents;

import lombok.RequiredArgsConstructor;

/**
 * Los eventos sin entregar del outbox (#298): los que han fallado alguna vez y siguen sin publicar. Volver a ponerlos en
 * la cola es dejar la fila como recién guardada; el relé los entrega en la pasada siguiente.
 */
@Component
@RequiredArgsConstructor
class OutboxFailedEvents implements FailedEvents {

    private final OutboxEventJpaRepository repository;

    @Override
    public long failed() {
        return repository.countByPublishedAtIsNullAndFailedAtIsNotNull();
    }

    @Override
    public long retrying() {
        return repository.countByPublishedAtIsNullAndNextAttemptAtIsNotNull();
    }

    @Override
    public List<FailedEvent> latest(int limit) {
        return repository.findUndelivered(Limit.of(limit)).stream().<FailedEvent>map(Row::of).toList();
    }

    @Override
    public int requeue() {
        return repository.requeueUndelivered();
    }

    /** Lo que se enseña de una fila: sin el último error, que es un mensaje interno. */
    private record Row(String type, UUID accountId, Instant occurredOn, Optional<Instant> nextAttemptAt)
            implements FailedEvent {

        static Row of(OutboxEventEntity row) {
            return new Row(row.eventType, row.accountId, row.occurredOn, Optional.ofNullable(row.nextAttemptAt));
        }
    }
}
