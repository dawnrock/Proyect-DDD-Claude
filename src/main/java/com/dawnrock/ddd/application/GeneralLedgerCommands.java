package com.dawnrock.ddd.application;

/**
 * Puerto de entrada de los asientos manuales del libro mayor (#260): el administrador, su gestor, asienta ajustes con un
 * motivo y los anula con un asiento que intercambia su debe y su haber. Nada se borra ni se cambia (R43, R44). Solo para
 * el administrador (R41). Contrato: {@code docs/contracts/manual-journal-entries.md}.
 */
public interface GeneralLedgerCommands {

    /**
     * Asienta un asiento manual (R43).
     *
     * @param caller  quien asienta
     * @param command líneas del asiento y motivo
     * @return el asiento asentado
     * @throws ForbiddenOperationException si quien lo pide no es administrador
     * @throws com.dawnrock.ddd.domain.model.InvalidJournalEntryException si el asiento incumple R43
     */
    ManualEntrySummary post(Caller caller, PostManualEntryCommand command);

    /**
     * Anula un asiento manual con un asiento de anulación (R44).
     *
     * @param caller  quien anula
     * @param command asiento que se anula y motivo
     * @return el asiento de anulación
     * @throws ForbiddenOperationException si quien lo pide no es administrador
     * @throws JournalEntryNotFoundException si no existe el asiento
     * @throws com.dawnrock.ddd.domain.model.EntryNotReversibleException si no es manual o ya está anulado
     */
    ManualEntrySummary reverse(Caller caller, ReverseEntryCommand command);
}
