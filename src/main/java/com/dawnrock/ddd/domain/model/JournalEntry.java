package com.dawnrock.ddd.domain.model;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Un asiento del libro mayor (#259): el registro contable de un suceso, con sus líneas al debe y al haber. Es un
 * agregado, con la identidad de su id y una fuente única ({@link JournalSource}). R38: tiene al menos dos líneas, cada
 * una con un importe positivo en la divisa del libro (el euro), y su debe es igual a su haber. Además, sus líneas tienen la
 * forma de su fuente: un ingreso es debe en caja y haber en depósitos de clientes, una retirada lo inverso, y un cambio
 * de divisa es debe en la posición en divisa (la única línea con importe en divisa), haber en caja y, si hay margen,
 * haber en ingresos por cambio (R39, R42). Todo se comprueba al crearlo y al reconstituirlo. La igualdad es por id.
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
        requireTheShapeOfItsSource();
    }

    /** Las líneas que corresponden a la fuente: las cuentas, sus lados y dónde va el importe en divisa. */
    private void requireTheShapeOfItsSource() {
        List<String> shape = lines.stream().map(line -> line.side() + " " + line.account()).sorted().toList();
        List<String> expected = switch (source.kind()) {
            case DEPOSIT -> List.of("CREDIT CUSTOMER_DEPOSITS", "DEBIT CASH");
            case WITHDRAWAL -> List.of("CREDIT CASH", "DEBIT CUSTOMER_DEPOSITS");
            case CURRENCY_EXCHANGE -> lines.size() == 2
                    ? List.of("CREDIT CASH", "DEBIT FOREIGN_CURRENCY_POSITION")
                    : List.of("CREDIT CASH", "CREDIT FX_INCOME", "DEBIT FOREIGN_CURRENCY_POSITION");
        };
        if (!shape.equals(expected)) {
            throw new IllegalArgumentException("Las líneas %s no son las de un asiento de %s"
                    .formatted(shape, source.kind()));
        }
        boolean foreignWhereItBelongs = lines.stream().allMatch(line -> line.foreignAmount().isPresent()
                == (line.account() == LedgerAccount.FOREIGN_CURRENCY_POSITION));
        if (!foreignWhereItBelongs) {
            throw new IllegalArgumentException(
                    "Solo la línea de la posición en divisa lleva el importe en divisa, y siempre lo lleva");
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

    /** El asiento de un ingreso (R42): debe en caja y haber en depósitos de clientes. La fuente es el movimiento. */
    public static JournalEntry forDeposit(MoneyDeposited event) {
        Objects.requireNonNull(event, "El evento del ingreso es obligatorio");
        return post(new JournalSource(JournalSource.Kind.DEPOSIT, event.transactionId()), event.accountId(),
                event.occurredOn(), List.of(
                        JournalLine.debit(LedgerAccount.CASH, event.amount()),
                        JournalLine.credit(LedgerAccount.CUSTOMER_DEPOSITS, event.amount())));
    }

    /** El asiento de una retirada aprobada (R42): lo inverso de un ingreso. La fuente es el movimiento. */
    public static JournalEntry forWithdrawal(MoneyWithdrawn event) {
        Objects.requireNonNull(event, "El evento de la retirada es obligatorio");
        return post(new JournalSource(JournalSource.Kind.WITHDRAWAL, event.transactionId()), event.accountId(),
                event.occurredOn(), List.of(
                        JournalLine.debit(LedgerAccount.CUSTOMER_DEPOSITS, event.amount()),
                        JournalLine.credit(LedgerAccount.CASH, event.amount())));
    }

    /**
     * El asiento de un cambio de divisa (R39): debe en la posición en divisa al valor de mercado (con el importe
     * original en su divisa), haber en caja por lo convertido y haber en ingresos por cambio por el margen ganado. Con
     * margen cero solo tiene dos líneas. La fuente es la cotización.
     */
    public static JournalEntry forCurrencyExchange(CurrencyExchanged event) {
        Objects.requireNonNull(event, "El evento del cambio es obligatorio");
        List<JournalLine> lines = new ArrayList<>();
        lines.add(JournalLine.debit(LedgerAccount.FOREIGN_CURRENCY_POSITION, event.marketValue(), event.original()));
        lines.add(JournalLine.credit(LedgerAccount.CASH, event.converted()));
        if (event.marginEarned().isPositive()) {
            lines.add(JournalLine.credit(LedgerAccount.FX_INCOME, event.marginEarned()));
        }
        return post(new JournalSource(JournalSource.Kind.CURRENCY_EXCHANGE, event.quoteId()), event.accountId(),
                event.occurredOn(), lines);
    }

    /**
     * Reconstruye un asiento ya guardado. Solo la usan los adaptadores de persistencia: comprueba que lo guardado cumple
     * R38 y tiene la forma de su fuente.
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
