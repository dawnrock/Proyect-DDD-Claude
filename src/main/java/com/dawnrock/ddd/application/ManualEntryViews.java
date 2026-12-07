package com.dawnrock.ddd.application;

import java.util.Currency;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.dawnrock.ddd.domain.model.EntrySide;
import com.dawnrock.ddd.domain.model.JournalEntry;
import com.dawnrock.ddd.domain.model.JournalLine;
import com.dawnrock.ddd.domain.model.JournalSource;
import com.dawnrock.ddd.domain.model.LedgerAccount;
import com.dawnrock.ddd.domain.model.MonetaryAmount;

/** Traduce entre los commands y las vistas de los asientos manuales (#260) y las líneas y los asientos del dominio. */
final class ManualEntryViews {

    private ManualEntryViews() {
    }

    static JournalLine toLine(ManualLineCommand command) {
        Optional<MonetaryAmount> foreign = command.foreignAmount().map(amount -> new MonetaryAmount(amount,
                Currency.getInstance(command.foreignCurrency().orElseThrow())));
        return JournalLine.manual(LedgerAccount.valueOf(command.account()), EntrySide.valueOf(command.side()),
                new MonetaryAmount(command.amount(), JournalLine.LEDGER_CURRENCY), foreign);
    }

    static ManualEntrySummary toSummary(JournalEntry entry, Optional<UUID> reversedBy) {
        Optional<UUID> reverses = Optional.of(entry.source()).filter(source -> source.kind() == JournalSource.Kind.REVERSAL)
                .map(JournalSource::id);
        List<ManualLineSummary> lines = entry.lines().stream()
                .map(line -> new ManualLineSummary(line.account().name(), line.side().name(), line.amount().amount(),
                        line.foreignAmount().map(MonetaryAmount::amount),
                        line.foreignAmount().map(foreign -> foreign.currency().getCurrencyCode())))
                .toList();
        return new ManualEntrySummary(entry.id(), entry.source().kind().name(), entry.bookedAt(),
                entry.postedBy().orElseThrow(), entry.reason().orElseThrow(), lines, reverses, reversedBy);
    }
}
