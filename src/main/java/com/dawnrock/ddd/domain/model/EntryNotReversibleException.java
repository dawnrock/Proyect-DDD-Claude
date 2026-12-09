package com.dawnrock.ddd.domain.model;

import java.util.UUID;

/** R44: solo un asiento manual se anula, y una sola vez (#260). */
public final class EntryNotReversibleException extends DomainException {

    private EntryNotReversibleException(String code, String spanishText, UUID entryId) {
        super(code, spanishText, entryId.toString());
    }

    /**
     * El asiento no es manual: un ingreso, una retirada, un cambio de divisa o una anulación.
     *
     * @param entryId asiento que se quiere anular
     * @return la excepción que indica que el asiento no es manual
     */
    public static EntryNotReversibleException notManual(UUID entryId) {
        return new EntryNotReversibleException("error.journal-entry.not-manual",
                "El asiento {0} no es manual: solo se anulan los asientos manuales", entryId);
    }

    /**
     * El asiento manual ya tiene su anulación.
     *
     * @param entryId asiento manual que ya tiene su anulación
     * @return la excepción que indica que el asiento ya está anulado
     */
    public static EntryNotReversibleException alreadyReversed(UUID entryId) {
        return new EntryNotReversibleException("error.journal-entry.already-reversed",
                "El asiento {0} ya está anulado", entryId);
    }
}
