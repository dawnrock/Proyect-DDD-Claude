package com.dawnrock.ddd.domain.model;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * R43 en los asientos manuales y las anulaciones (#260), fuera de {@link JournalEntry} para que el agregado quede corto.
 * Un código por regla en {@link InvalidJournalEntryException}.
 */
final class ManualEntryRules {

    private ManualEntryRules() {
    }

    /** R43, que vale también para una anulación (R44): las mismas líneas con los lados cambiados. */
    static void require(JournalSource source, UUID id, Optional<UUID> customerAccount,
                                    List<JournalLine> lines, Optional<String> reason, Optional<String> postedBy) {
        requireItsOwnShape(source, id, customerAccount, postedBy);
        requireAReason(reason);
        if (lines.size() < 2) {
            throw InvalidJournalEntryException.lines();
        }
        if (!JournalLine.total(lines, EntrySide.DEBIT).equals(JournalLine.total(lines, EntrySide.CREDIT))) {
            throw InvalidJournalEntryException.unbalanced();
        }
        if (lines.stream().anyMatch(line -> line.account() == LedgerAccount.CUSTOMER_DEPOSITS)) {
            throw InvalidJournalEntryException.customerDeposits();
        }
        if (!JournalLine.foreignAmountOnlyOnThePosition(lines)) {
            throw InvalidJournalEntryException.foreignAmount();
        }
    }

    /**
     * Sin cuenta de cliente, con autor, y como fuente el propio asiento si es manual u otro asiento si es una anulación: no
     * son reglas del usuario.
     */
    private static void requireItsOwnShape(JournalSource source, UUID id, Optional<UUID> customerAccount,
                                           Optional<String> postedBy) {
        if (customerAccount.isPresent()) {
            throw new IllegalArgumentException("Un asiento de %s no se refiere a una cuenta de cliente"
                    .formatted(source.kind()));
        }
        requireItsSource(source, id);
        if (postedBy.isEmpty() || postedBy.get().isBlank()) {
            throw new IllegalArgumentException("Un asiento de %s lleva a quien lo asentó".formatted(source.kind()));
        }
    }

    /** Un asiento manual es su propia fuente; una anulación, la de otro asiento. */
    private static void requireItsSource(JournalSource source, UUID id) {
        boolean ownSource = source.id().equals(id);
        if (source.kind() == JournalSource.Kind.MANUAL && !ownSource) {
            throw new IllegalArgumentException("La fuente de un asiento manual es el propio asiento");
        }
        if (source.kind() == JournalSource.Kind.REVERSAL && ownSource) {
            throw new IllegalArgumentException("Una anulación no se anula a sí misma");
        }
    }

    private static void requireAReason(Optional<String> reason) {
        if (reason.isEmpty() || reason.get().isBlank() || reason.get().length() > JournalEntry.MAX_REASON_LENGTH) {
            throw InvalidJournalEntryException.reason();
        }
    }
}
