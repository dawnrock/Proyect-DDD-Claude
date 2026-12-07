package com.dawnrock.ddd.support;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.dawnrock.ddd.domain.model.AlreadyRevaluedException;
import com.dawnrock.ddd.domain.model.JournalEntry;
import com.dawnrock.ddd.domain.model.JournalEntryRepository;
import com.dawnrock.ddd.domain.model.JournalSource;
import com.dawnrock.ddd.domain.model.Revaluation;

/** Un libro en el que otra pasada gana la carrera (#261): guardar una revalorización choca con la fuente única (R46). */
public record RacingJournal(JournalEntryRepository delegate) implements JournalEntryRepository {

    @Override
    public JournalEntry save(JournalEntry entry) {
        if (entry.source().kind() == JournalSource.Kind.REVALUATION) {
            Revaluation revaluation = entry.revaluation().orElseThrow();
            throw new AlreadyRevaluedException(revaluation.currency(), revaluation.rateDate());
        }
        return delegate.save(entry);
    }

    @Override
    public boolean existsFor(JournalSource source) {
        return delegate.existsFor(source);
    }

    @Override
    public Optional<JournalEntry> findById(UUID id) {
        return delegate.findById(id);
    }

    @Override
    public List<JournalEntry> findAll() {
        return delegate.findAll();
    }
}
