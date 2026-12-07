package com.dawnrock.ddd.adapter.out.persistence;

import java.util.List;
import java.util.Objects;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

import com.dawnrock.ddd.domain.model.JournalEntry;
import com.dawnrock.ddd.domain.model.JournalEntryRepository;
import com.dawnrock.ddd.domain.model.JournalSource;

/**
 * Adaptador de salida JPA del puerto {@link JournalEntryRepository} (#259, ADR 0019): un asiento por fila y sus líneas
 * en {@code journal_line}. Corre dentro de la transacción del llamador (el relé del outbox).
 *
 * <p>La fuente es única en la base: si dos entregas del mismo evento llegan a la vez, la segunda falla al guardar
 * con {@code DataIntegrityViolationException} (se guarda con {@code flush}, así salta aquí) y su transacción se deshace;
 * en el reintento {@code existsFor} ya es verdadero y no se asienta nada.
 */
@Repository
@RequiredArgsConstructor
class JpaJournalEntryRepository implements JournalEntryRepository {

    private final JournalEntryJpaRepository rows;

    @Override
    public JournalEntry save(JournalEntry entry) {
        Objects.requireNonNull(entry, "El asiento a guardar es obligatorio");
        rows.saveAndFlush(JournalEntryMapper.copyInto(entry, new JournalEntryEntity(entry.id())));
        return entry;
    }

    @Override
    public boolean existsFor(JournalSource source) {
        Objects.requireNonNull(source, "La fuente del asiento es obligatoria");
        return rows.existsBySourceKindAndSourceId(source.kind().name(), source.id());
    }

    @Override
    public List<JournalEntry> findAll() {
        return rows.findAllWithLines().stream().map(JournalEntryMapper::toDomain).toList();
    }
}
