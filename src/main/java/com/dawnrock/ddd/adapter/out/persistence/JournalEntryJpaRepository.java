package com.dawnrock.ddd.adapter.out.persistence;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

/** Acceso de Spring Data a las filas de los asientos del libro mayor (#259). Solo lo usa {@link JpaJournalEntryRepository}. */
interface JournalEntryJpaRepository extends JpaRepository<JournalEntryEntity, UUID> {

    boolean existsBySourceKindAndSourceId(String sourceKind, UUID sourceId);

    /** Todos los asientos con sus líneas en una sola consulta, en el orden en que se asentaron. */
    @Query("select distinct e from JournalEntryEntity e left join fetch e.lines order by e.bookedAt, e.id")
    List<JournalEntryEntity> findAllWithLines();
}
