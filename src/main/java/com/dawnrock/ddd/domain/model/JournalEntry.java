package com.dawnrock.ddd.domain.model;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Un asiento del libro mayor (#259): el registro contable de un suceso, con sus líneas al debe y al haber. Es un
 * agregado, con la identidad de su id y una fuente única ({@link JournalSource}). R38: tiene al menos dos líneas, cada
 * una con un importe positivo en la divisa del libro (el euro), y su debe es igual a su haber; se comprueba al crearlo
 * y al reconstituirlo. La igualdad es por id.
 */
public final class JournalEntry {

    private final UUID id;
    private final JournalSource source;
    private final UUID accountId;
    private final Instant bookedAt;
    private final List<JournalLine> lines;

    private JournalEntry(UUID id, JournalSource source, UUID accountId, Instant bookedAt, List<JournalLine> lines) {
        this.id = Objects.requireNonNull(id, "El id del asiento es obligatorio");
        this.source = Objects.requireNonNull(source, "La fuente del asiento es obligatoria");
        this.accountId = Objects.requireNonNull(accountId, "La cuenta del asiento es obligatoria");
        this.bookedAt = Objects.requireNonNull(bookedAt, "El instante del asiento es obligatorio");
        this.lines = List.copyOf(Objects.requireNonNull(lines, "Las líneas del asiento son obligatorias"));
        if (this.lines.size() < 2) {
            throw new IllegalArgumentException("Un asiento tiene al menos dos líneas: " + this.lines.size());
        }
        if (!total(EntrySide.DEBIT).equals(total(EntrySide.CREDIT))) {
            throw new IllegalArgumentException("El debe %s y el haber %s del asiento deben ser iguales"
                    .formatted(total(EntrySide.DEBIT), total(EntrySide.CREDIT)));
        }
    }

    /**
     * Asienta un suceso a {@code bookedAt}.
     *
     * @throws IllegalArgumentException si no cumple R38
     */
    static JournalEntry post(JournalSource source, UUID accountId, Instant bookedAt, List<JournalLine> lines) {
        return new JournalEntry(UUID.randomUUID(), source, accountId, bookedAt, lines);
    }

    /**
     * Reconstruye un asiento ya guardado. Solo la usan los adaptadores de persistencia: comprueba que lo guardado cumple
     * R38.
     *
     * @throws IllegalStateException si lo guardado no cumple R38
     */
    public static JournalEntry reconstitute(UUID id, JournalSource source, UUID accountId, Instant bookedAt,
                                            List<JournalLine> lines) {
        try {
            return new JournalEntry(id, source, accountId, bookedAt, lines);
        } catch (IllegalArgumentException incoherent) {
            throw new IllegalStateException("El asiento guardado %s no cumple R38: %s"
                    .formatted(id, incoherent.getMessage()), incoherent);
        }
    }

    public UUID id() {
        return id;
    }

    public JournalSource source() {
        return source;
    }

    /** La cuenta corriente del cliente a la que se refiere el suceso. */
    public UUID accountId() {
        return accountId;
    }

    public Instant bookedAt() {
        return bookedAt;
    }

    public List<JournalLine> lines() {
        return lines;
    }

    /** La suma del debe. */
    public MonetaryAmount debits() {
        return total(EntrySide.DEBIT);
    }

    /** La suma del haber. */
    public MonetaryAmount credits() {
        return total(EntrySide.CREDIT);
    }

    private MonetaryAmount total(EntrySide side) {
        return lines.stream()
                .filter(line -> line.side() == side)
                .map(JournalLine::amount)
                .reduce(MonetaryAmount.zero(JournalLine.LEDGER_CURRENCY), MonetaryAmount::add);
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof JournalEntry that)) {
            return false;
        }
        return id.equals(that.id);
    }

    @Override
    public int hashCode() {
        return id.hashCode();
    }

    @Override
    public String toString() {
        return "Asiento %s de %s (%s)".formatted(id, source.kind(), debits());
    }
}
