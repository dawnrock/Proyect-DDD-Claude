package com.dawnrock.ddd.adapter.out.persistence;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

import com.dawnrock.ddd.domain.model.JournalEntry;
import com.dawnrock.ddd.domain.model.JournalEntryRepository;
import com.dawnrock.ddd.domain.model.JournalSource;

/**
 * Solo para tests (#259): la aplicación usa el adaptador JPA. Cumple el mismo contrato del puerto
 * {@link JournalEntryRepository}.
 */
class InMemoryJournalEntryRepository implements JournalEntryRepository {

    private final Map<JournalSource, JournalEntry> entries = new ConcurrentHashMap<>();

    @Override
    public JournalEntry save(JournalEntry entry) {
        Objects.requireNonNull(entry, "El asiento a guardar es obligatorio");
        if (entries.putIfAbsent(entry.source(), entry) != null) {
            throw new IllegalStateException("Ya hay un asiento de " + entry.source());
        }
        return entry;
    }

    @Override
    public boolean existsFor(JournalSource source) {
        Objects.requireNonNull(source, "La fuente del asiento es obligatoria");
        return entries.containsKey(source);
    }

    @Override
    public List<JournalEntry> findAll() {
        return entries.values().stream()
                .sorted(Comparator.comparing(JournalEntry::bookedAt).thenComparing(JournalEntry::id))
                .toList();
    }
}
