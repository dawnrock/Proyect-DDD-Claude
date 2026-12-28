package com.dawnrock.ddd.adapter.out.event;

import java.time.Instant;
import java.util.List;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

/** Repositorio de Spring Data del outbox de eventos (#165). */
interface OutboxEventJpaRepository extends JpaRepository<OutboxEventEntity, Long> {

    /** Eventos que toca entregar: ni publicados, ni fallidos, ni esperando a su siguiente intento, en su orden. */
    @Query("""
            select e from OutboxEventEntity e
            where e.publishedAt is null and e.failedAt is null
              and (e.nextAttemptAt is null or e.nextAttemptAt <= :now)
            order by e.id""")
    List<OutboxEventEntity> findDue(Instant now, Limit limit);

    /** Borra los eventos publicados antes de {@code cutoff}; los pendientes y los fallidos se quedan. */
    long deleteByPublishedAtBefore(Instant cutoff);
}
