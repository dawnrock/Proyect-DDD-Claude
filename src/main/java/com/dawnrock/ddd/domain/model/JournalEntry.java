package com.dawnrock.ddd.domain.model;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Un asiento del libro mayor (#259): el registro contable de un suceso, con sus líneas al debe y al haber. Es un
 * agregado, con la identidad de su id y una fuente única ({@link JournalSource}). R38: tiene al menos dos líneas, cada
 * una con un importe positivo en la divisa del libro (el euro), y su debe es igual a su haber. Además, sus líneas tienen la
 * forma de su fuente: un ingreso es debe en caja y haber en depósitos de clientes, una retirada lo inverso, y un cambio
 * de divisa es debe en la posición en divisa (la única línea con importe en divisa), haber en caja y, si hay margen,
 * haber en ingresos por cambio (R39, R42). Todo se comprueba al crearlo y al reconstituirlo. La igualdad es por id.
 *
 * <p>El administrador también asienta ajustes a mano (#260): un asiento {@code MANUAL} lleva un motivo y quien lo asentó,
 * no se refiere a una cuenta de cliente, tiene líneas libres que cuadran, nunca toca los depósitos de clientes y solo
 * lleva importe en divisa en la posición en divisa, donde siempre lo lleva (R43). Un asiento no se cambia ni se borra: se
 * anula con otro {@code REVERSAL} (R44).
 */
public final class JournalEntry {

    /** Longitud máxima del motivo de un asiento manual o de una anulación. */
    public static final int MAX_REASON_LENGTH = 500;

    private final UUID id;
    private final JournalSource source;
    private final Optional<UUID> customerAccount;
    private final Instant bookedAt;
    private final List<JournalLine> lines;
    private final Optional<String> reason;
    private final Optional<String> postedBy;

    private JournalEntry(UUID id, JournalSource source, Optional<UUID> customerAccount, Instant bookedAt,
                         List<JournalLine> lines, Optional<String> reason, Optional<String> postedBy) {
        this.id = Objects.requireNonNull(id, "El id del asiento es obligatorio");
        this.source = Objects.requireNonNull(source, "La fuente del asiento es obligatoria");
        this.customerAccount = Objects.requireNonNull(customerAccount, "La cuenta del asiento es obligatoria (aunque vacía)");
        this.bookedAt = Objects.requireNonNull(bookedAt, "El instante del asiento es obligatorio");
        this.lines = List.copyOf(Objects.requireNonNull(lines, "Las líneas del asiento son obligatorias"));
        this.reason = Objects.requireNonNull(reason, "El motivo del asiento es obligatorio (aunque vacío)");
        this.postedBy = Objects.requireNonNull(postedBy, "Quien asienta es obligatorio (aunque vacío)");
        if (source.kind().isPostedByAdministrator()) {
            requireTheRulesOfAManualEntry();
        } else {
            requireTheRulesOfAnAutomaticEntry();
        }
    }

    private void requireTheRulesOfAnAutomaticEntry() {
        if (customerAccount.isEmpty() || reason.isPresent() || postedBy.isPresent()) {
            throw new IllegalArgumentException(
                    "Un asiento de %s lleva la cuenta del cliente y no lleva motivo ni autor".formatted(source.kind()));
        }
        if (lines.size() < 2) {
            throw new IllegalArgumentException("Un asiento tiene al menos dos líneas: " + lines.size());
        }
        if (!total(EntrySide.DEBIT).equals(total(EntrySide.CREDIT))) {
            throw new IllegalArgumentException("El debe %s y el haber %s del asiento deben ser iguales"
                    .formatted(total(EntrySide.DEBIT), total(EntrySide.CREDIT)));
        }
        requireTheShapeOfItsSource();
    }

    /** R43, que vale también para una anulación (R44): las mismas líneas con los lados cambiados. */
    private void requireTheRulesOfAManualEntry() {
        if (customerAccount.isPresent()) {
            throw new IllegalArgumentException("Un asiento de %s no se refiere a una cuenta de cliente"
                    .formatted(source.kind()));
        }
        if (source.kind() == JournalSource.Kind.MANUAL && !source.id().equals(id)) {
            throw new IllegalArgumentException("La fuente de un asiento manual es el propio asiento");
        }
        if (postedBy.isEmpty() || postedBy.get().isBlank()) {
            throw new IllegalArgumentException("Un asiento de %s lleva a quien lo asentó".formatted(source.kind()));
        }
        if (reason.isEmpty() || reason.get().isBlank() || reason.get().length() > MAX_REASON_LENGTH) {
            throw InvalidJournalEntryException.reason();
        }
        if (lines.size() < 2) {
            throw InvalidJournalEntryException.lines();
        }
        if (!total(EntrySide.DEBIT).equals(total(EntrySide.CREDIT))) {
            throw InvalidJournalEntryException.unbalanced();
        }
        if (lines.stream().anyMatch(line -> line.account() == LedgerAccount.CUSTOMER_DEPOSITS)) {
            throw InvalidJournalEntryException.customerDeposits();
        }
        boolean foreignWhereItBelongs = lines.stream().allMatch(line -> line.foreignAmount().isPresent()
                == (line.account() == LedgerAccount.FOREIGN_CURRENCY_POSITION));
        if (!foreignWhereItBelongs) {
            throw InvalidJournalEntryException.foreignAmount();
        }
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
            case MANUAL, REVERSAL -> throw new IllegalStateException("Las líneas de un asiento manual son libres");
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
        Objects.requireNonNull(accountId, "La cuenta del asiento es obligatoria");
        return new JournalEntry(UUID.randomUUID(), source, Optional.of(accountId), bookedAt, lines, Optional.empty(),
                Optional.empty());
    }

    /**
     * Asienta un ajuste manual del administrador (R43): al menos dos líneas que cuadran, ninguna en los depósitos de
     * clientes, con su importe en divisa solo en la posición en divisa, y con un motivo de 500 caracteres como mucho.
     *
     * @param postedBy el usuario del administrador, que queda en el asiento
     * @throws InvalidJournalEntryException si incumple R43, con un código por regla
     */
    public static JournalEntry postManual(List<JournalLine> lines, String reason, String postedBy, Instant bookedAt) {
        Objects.requireNonNull(postedBy, "Quien asienta es obligatorio");
        UUID id = UUID.randomUUID();
        return new JournalEntry(id, new JournalSource(JournalSource.Kind.MANUAL, id), Optional.empty(), bookedAt,
                lines, Optional.of(Objects.requireNonNull(reason, "El motivo del asiento es obligatorio")),
                Optional.of(postedBy));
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
     * R38 y tiene la forma de su fuente, o R43 si es manual.
     *
     * @throws IllegalStateException si lo guardado no cumple R38 ni R43
     */
    public static JournalEntry reconstitute(UUID id, JournalSource source, Optional<UUID> customerAccount,
                                            Instant bookedAt, List<JournalLine> lines, Optional<String> reason,
                                            Optional<String> postedBy) {
        try {
            return new JournalEntry(id, source, customerAccount, bookedAt, lines, reason, postedBy);
        } catch (IllegalArgumentException | InvalidJournalEntryException incoherent) {
            throw new IllegalStateException("El asiento guardado %s no cumple R38 ni R43: %s"
                    .formatted(id, incoherent.getMessage()), incoherent);
        }
    }

    /**
     * Anula este asiento manual (R44) con un asiento nuevo: las mismas líneas, en el mismo orden y en el lado contrario,
     * con su motivo y su autor. Su fuente es (REVERSAL, id de este asiento), única en el libro: un asiento no se anula
     * dos veces. Este asiento no cambia.
     *
     * @param postedBy el usuario del administrador que anula
     * @throws EntryNotReversibleException  si este asiento no es manual (un suceso del banco o una anulación)
     * @throws InvalidJournalEntryException si el motivo está en blanco o pasa de 500 caracteres
     */
    public JournalEntry reverse(String reason, String postedBy, Instant bookedAt) {
        if (source.kind() != JournalSource.Kind.MANUAL) {
            throw EntryNotReversibleException.notManual(id);
        }
        Objects.requireNonNull(postedBy, "Quien anula es obligatorio");
        return new JournalEntry(UUID.randomUUID(), new JournalSource(JournalSource.Kind.REVERSAL, id), Optional.empty(),
                bookedAt, lines.stream().map(JournalLine::opposite).toList(),
                Optional.of(Objects.requireNonNull(reason, "El motivo de la anulación es obligatorio")),
                Optional.of(postedBy));
    }

    public UUID id() {
        return id;
    }

    public JournalSource source() {
        return source;
    }

    /** La cuenta corriente del cliente a la que se refiere el suceso; vacía en un asiento manual o una anulación. */
    public Optional<UUID> customerAccount() {
        return customerAccount;
    }

    /** Por qué se asentó; solo en un asiento manual o una anulación. */
    public Optional<String> reason() {
        return reason;
    }

    /** El usuario del administrador que lo asentó; solo en un asiento manual o una anulación. */
    public Optional<String> postedBy() {
        return postedBy;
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
