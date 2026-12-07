package com.dawnrock.ddd.application;

import java.util.UUID;

/** No existe el asiento pedido (#260). La presentación lo traduce a 404. */
public class JournalEntryNotFoundException extends NotFoundException {

    public JournalEntryNotFoundException(UUID entryId) {
        super("error.journal-entry.not-found", "No existe el asiento {0}", entryId.toString());
    }
}
