package com.dawnrock.ddd.adapter.out.event;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import jakarta.persistence.LockModeType;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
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

    /**
     * La fila, bloqueada hasta el final de la transacción: un reintento a mano que llegue mientras se anota un fallo espera
     * a que termine, en lugar de perderse.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<OutboxEventEntity> findLockedById(Long id);

    /** Cuántos agotaron sus intentos. */
    long countByPublishedAtIsNullAndFailedAtIsNotNull();

    /** Cuántos han fallado y esperan a su siguiente intento. */
    long countByPublishedAtIsNullAndNextAttemptAtIsNotNull();

    /** Los que han fallado alguna vez y siguen sin entregar, del más nuevo al más antiguo. */
    @Query("""
            select e from OutboxEventEntity e
            where e.publishedAt is null and (e.failedAt is not null or e.nextAttemptAt is not null)
            order by e.id desc""")
    List<OutboxEventEntity> findUndelivered(Limit limit);

    /**
     * Deja como recién guardados los que han fallado alguna vez y siguen sin entregar; {@code lastError} se conserva como
     * rastro. En una sola sentencia, para no volver a poner en la cola uno que el relé acaba de entregar.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update OutboxEventEntity e set e.attempts = 0, e.failedAt = null, e.nextAttemptAt = null
            where e.publishedAt is null and (e.failedAt is not null or e.nextAttemptAt is not null)""")
    int requeueUndelivered();

    /** Borra los eventos publicados antes de {@code cutoff}; los pendientes y los fallidos se quedan. */
    long deleteByPublishedAtBefore(Instant cutoff);
}
