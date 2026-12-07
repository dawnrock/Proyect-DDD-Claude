package com.dawnrock.ddd.domain.model;

import java.util.List;

/**
 * Puerto de salida del agregado {@link JournalEntry} (#259): guarda y recupera asientos del libro mayor, sin saber
 * dónde. Lo implementa un adaptador de {@code adapter.out.persistence}.
 *
 * <p>Contrato común a cualquier implementación: {@code JournalEntryRepositoryContract} (tests).
 */
public interface JournalEntryRepository {

    /**
     * Guarda un asiento nuevo. Los asientos no se modifican: no hay actualización.
     *
     * @throws NullPointerException si el asiento es nulo
     */
    JournalEntry save(JournalEntry entry);

    /** Si ya hay un asiento de ese suceso: la fuente es única, y así un evento entregado dos veces no se asienta dos. */
    boolean existsFor(JournalSource source);

    /** Todos los asientos, en el orden en que se asentaron. */
    List<JournalEntry> findAll();
}
