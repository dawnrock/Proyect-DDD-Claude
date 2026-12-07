package com.dawnrock.ddd.adapter.out.persistence;

import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Repository;

import com.dawnrock.ddd.domain.model.AlreadyRevaluedException;
import com.dawnrock.ddd.domain.model.EntryNotReversibleException;
import com.dawnrock.ddd.domain.model.JournalEntry;
import com.dawnrock.ddd.domain.model.JournalEntryRepository;
import com.dawnrock.ddd.domain.model.JournalSource;
import com.dawnrock.ddd.domain.model.Revaluation;

/**
 * Adaptador de salida JPA del puerto {@link JournalEntryRepository} (#259, ADR 0019): un asiento por fila y sus líneas
 * en {@code journal_line}. Corre dentro de la transacción del llamador (el relé del outbox).
 *
 * <p>La fuente es única en la base: si dos entregas del mismo evento llegan a la vez, la segunda falla al guardar
 * con {@code DataIntegrityViolationException} (se guarda con {@code flush}, así salta aquí) y su transacción se deshace;
 * en el reintento {@code existsFor} ya es verdadero y no se asienta nada. Para una anulación (#260) la excepción es
 * {@link EntryNotReversibleException#alreadyReversed}: dos administradores que anulan el mismo asiento a la vez reciben
 * 422, no un error del servidor. Para una revalorización (#261) es {@link AlreadyRevaluedException}.
 */
@Repository
@RequiredArgsConstructor
class JpaJournalEntryRepository implements JournalEntryRepository {

    /** El índice único de la fuente de V5: un suceso se asienta una vez y un asiento se anula una vez. */
    private static final String UNIQUE_SOURCE = "uk_journal_entry_source";

    private final JournalEntryJpaRepository rows;

    @Override
    public JournalEntry save(JournalEntry entry) {
        Objects.requireNonNull(entry, "El asiento a guardar es obligatorio");
        try {
            rows.saveAndFlush(JournalEntryMapper.copyInto(entry, new JournalEntryEntity(entry.id())));
        } catch (DataIntegrityViolationException duplicated) {
            throw translate(entry, duplicated);
        }
        return entry;
    }

    /**
     * Dos anulaciones del mismo asiento a la vez (R44) o dos revalorizaciones de la misma divisa y fecha del tipo (R46):
     * la segunda choca con el índice único de la fuente. Solo ese choque es «ya anulado» o «ya revalorizada»; cualquier
     * otra restricción, y las demás fuentes (el outbox), sigue como está.
     */
    private static RuntimeException translate(JournalEntry entry, DataIntegrityViolationException duplicated) {
        if (!violatesTheUniqueSource(duplicated)) {
            return duplicated;
        }
        return switch (entry.source().kind()) {
            case REVERSAL -> EntryNotReversibleException.alreadyReversed(entry.source().id());
            case REVALUATION -> {
                Revaluation revaluation = entry.revaluation().orElseThrow();
                yield new AlreadyRevaluedException(revaluation.currency(), revaluation.rateDate());
            }
            default -> duplicated;
        };
    }

    /** Si el fallo es el del índice único de la fuente: lo nombra el mensaje de alguna causa (H2 lo da en mayúsculas). */
    private static boolean violatesTheUniqueSource(DataIntegrityViolationException failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            String message = cause.getMessage();
            if (message != null && message.toLowerCase(Locale.ROOT).contains(UNIQUE_SOURCE)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean existsFor(JournalSource source) {
        Objects.requireNonNull(source, "La fuente del asiento es obligatoria");
        return rows.existsBySourceKindAndSourceId(source.kind().name(), source.id());
    }

    @Override
    public Optional<JournalEntry> findById(UUID id) {
        Objects.requireNonNull(id, "El id del asiento es obligatorio");
        return rows.findById(id).map(JournalEntryMapper::toDomain);
    }

    @Override
    public List<JournalEntry> findAll() {
        return rows.findAllWithLines().stream().map(JournalEntryMapper::toDomain).toList();
    }
}
