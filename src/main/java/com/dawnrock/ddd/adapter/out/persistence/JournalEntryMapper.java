package com.dawnrock.ddd.adapter.out.persistence;

import java.util.Currency;
import java.util.List;
import java.util.Optional;

import com.dawnrock.ddd.domain.model.EntrySide;
import com.dawnrock.ddd.domain.model.JournalEntry;
import com.dawnrock.ddd.domain.model.JournalLine;
import com.dawnrock.ddd.domain.model.JournalSource;
import com.dawnrock.ddd.domain.model.LedgerAccount;
import com.dawnrock.ddd.domain.model.MonetaryAmount;

/**
 * Traduce entre el agregado {@link JournalEntry} y su fila (#259). Para leer reconstituye el agregado con
 * {@code reconstitute(...)}, que comprueba R38 (y R43 en los asientos manuales) sobre lo guardado.
 */
final class JournalEntryMapper {

    private JournalEntryMapper() {
    }

    /**
     * @throws IllegalStateException si lo guardado no es coherente: un tipo, una cuenta o un lado desconocidos, una línea
     *                               inválida, o un asiento que no cumple R38 o la forma de su fuente
     */
    static JournalEntry toDomain(JournalEntryEntity entity) {
        JournalSource source;
        List<JournalLine> lines;
        try {
            source = new JournalSource(JournalSource.Kind.valueOf(entity.sourceKind), entity.sourceId);
            lines = entity.lines.stream().map(JournalEntryMapper::toLine).toList();
        } catch (IllegalArgumentException incoherent) {
            throw new IllegalStateException("El asiento guardado %s no es coherente: %s"
                    .formatted(entity.id, incoherent.getMessage()), incoherent);
        }
        return JournalEntry.reconstitute(entity.id, source, Optional.ofNullable(entity.accountId), entity.bookedAt, lines,
                Optional.ofNullable(entity.reason), Optional.ofNullable(entity.postedBy));
    }

    /** Copia el asiento en su fila, con sus líneas en orden. */
    static JournalEntryEntity copyInto(JournalEntry entry, JournalEntryEntity entity) {
        entity.sourceKind = entry.source().kind().name();
        entity.sourceId = entry.source().id();
        entity.accountId = entry.customerAccount().orElse(null);
        entity.bookedAt = entry.bookedAt();
        entity.reason = entry.reason().orElse(null);
        entity.postedBy = entry.postedBy().orElse(null);
        entity.lines.clear();
        entry.lines().forEach(line -> entity.lines.add(toRow(line)));
        return entity;
    }

    private static JournalLine toLine(JournalLineEntity row) {
        Optional<MonetaryAmount> foreign = Optional.ofNullable(row.foreignAmount).map(
                amount -> new MonetaryAmount(amount, Currency.getInstance(row.foreignCurrency)));
        return new JournalLine(LedgerAccount.valueOf(row.ledgerAccount), EntrySide.valueOf(row.side),
                new MonetaryAmount(row.amount, Currency.getInstance(row.currency)), foreign);
    }

    private static JournalLineEntity toRow(JournalLine line) {
        JournalLineEntity row = new JournalLineEntity();
        row.ledgerAccount = line.account().name();
        row.side = line.side().name();
        row.amount = line.amount().amount();
        row.currency = line.amount().currency().getCurrencyCode();
        row.foreignAmount = line.foreignAmount().map(MonetaryAmount::amount).orElse(null);
        row.foreignCurrency = line.foreignAmount().map(foreign -> foreign.currency().getCurrencyCode()).orElse(null);
        return row;
    }
}
