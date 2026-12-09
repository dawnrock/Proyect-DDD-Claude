package com.dawnrock.ddd.domain.model;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Puerto de salida del agregado {@link JournalEntry} (#259): guarda y recupera asientos del libro mayor, sin saber
 * dónde. Lo implementa un adaptador de {@code adapter.out.persistence}.
 *
 * <p>Contrato común a cualquier implementación: {@code JournalEntryRepositoryContract} (tests).
 */
public interface JournalEntryRepository {

    /**
     * Guarda un asiento nuevo. Los asientos no se modifican: no hay actualización. La fuente es única: guardar dos
     * asientos del mismo suceso falla; en una segunda anulación (R44) falla con
     * {@link EntryNotReversibleException#alreadyReversed}, también si dos se guardan a la vez; en una segunda
     * revalorización de la misma divisa y fecha del tipo (R46), con {@link AlreadyRevaluedException}.
     *
     * @param entry el asiento nuevo
     * @return el asiento guardado
     * @throws NullPointerException si el asiento es nulo
     * @throws EntryNotReversibleException si ya hay una anulación de ese asiento
     * @throws AlreadyRevaluedException si ya hay una revalorización de esa divisa con el tipo de esa fecha
     */
    JournalEntry save(JournalEntry entry);

    /**
     * Si ya hay un asiento de ese suceso: la fuente es única, y así un evento entregado dos veces no se asienta dos.
     *
     * @param source el origen del suceso
     * @return {@code true} si ya hay un asiento de ese origen
     */
    boolean existsFor(JournalSource source);

    /**
     * El asiento con ese id, o vacío si no existe.
     *
     * @param id el id del asiento
     * @return el asiento, o vacío si no existe
     */
    Optional<JournalEntry> findById(UUID id);

    /**
     * Todos los asientos, en el orden en que se asentaron.
     *
     * @return todos los asientos guardados, en el orden en que se asentaron
     */
    List<JournalEntry> findAll();
}
