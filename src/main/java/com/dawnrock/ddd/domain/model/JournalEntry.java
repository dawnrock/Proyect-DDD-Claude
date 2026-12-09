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
    private final Optional<Revaluation> revaluation;

    private JournalEntry(UUID id, JournalSource source, Optional<UUID> customerAccount, Instant bookedAt,
                         List<JournalLine> lines, Optional<String> reason, Optional<String> postedBy,
                         Optional<Revaluation> revaluation) {
        this.id = Objects.requireNonNull(id, "El id del asiento es obligatorio");
        this.source = Objects.requireNonNull(source, "La fuente del asiento es obligatoria");
        this.customerAccount = Objects.requireNonNull(customerAccount,
                "La cuenta del asiento es obligatoria (aunque vacía)");
        this.bookedAt = Objects.requireNonNull(bookedAt, "El instante del asiento es obligatorio");
        this.lines = List.copyOf(Objects.requireNonNull(lines, "Las líneas del asiento son obligatorias"));
        this.reason = Objects.requireNonNull(reason, "El motivo del asiento es obligatorio (aunque vacío)");
        this.postedBy = Objects.requireNonNull(postedBy, "Quien asienta es obligatorio (aunque vacío)");
        this.revaluation = Objects.requireNonNull(revaluation, "La revalorización del asiento es obligatoria (aunque vacía)");
        if (source.kind().isPostedByAdministrator()) {
            ManualEntryRules.require(this.source, this.id, this.customerAccount, this.lines, this.reason,
                    this.postedBy);
            if (this.revaluation.isPresent()) {
                throw new IllegalArgumentException(
                        "Un asiento de %s no lleva una revalorización".formatted(source.kind()));
            }
        } else {
            AutomaticEntryRules.require(this.source, this.customerAccount, this.lines, this.reason,
                    this.postedBy, this.revaluation);
        }
    }

    /** La suma de un lado. */
    private MonetaryAmount total(EntrySide side) {
        return JournalLine.total(lines, side);
    }

    /**
     * Asienta un suceso a {@code bookedAt}.
     *
     * @throws IllegalArgumentException si no cumple R38
     */
    static JournalEntry post(JournalSource source, UUID accountId, Instant bookedAt, List<JournalLine> lines) {
        Objects.requireNonNull(accountId, "La cuenta del asiento es obligatoria");
        return new JournalEntry(UUID.randomUUID(), source, Optional.of(accountId), bookedAt, lines, Optional.empty(),
                Optional.empty(), Optional.empty());
    }

    /**
     * Asienta un ajuste manual del administrador (R43): al menos dos líneas que cuadran, ninguna en los depósitos de
     * clientes, con su importe en divisa solo en la posición en divisa, y con un motivo de 500 caracteres como mucho.
     *
     * @param lines    los apuntes del asiento
     * @param reason   el motivo, como mucho 500 caracteres
     * @param postedBy el usuario del administrador, que queda en el asiento
     * @param bookedAt el instante en que se asienta
     * @return el asiento manual, con su id nuevo
     * @throws InvalidJournalEntryException si incumple R43, con un código por regla
     */
    public static JournalEntry postManual(List<JournalLine> lines, String reason, String postedBy, Instant bookedAt) {
        Objects.requireNonNull(postedBy, "Quien asienta es obligatorio");
        UUID id = UUID.randomUUID();
        return new JournalEntry(id, new JournalSource(JournalSource.Kind.MANUAL, id), Optional.empty(), bookedAt,
                lines, Optional.of(Objects.requireNonNull(reason, "El motivo del asiento es obligatorio")),
                Optional.of(postedBy), Optional.empty());
    }

    /**
     * El asiento de un ingreso (R42): debe en caja y haber en depósitos de clientes. La fuente es el movimiento.
     *
     * @param event el evento del ingreso
     * @return el asiento del ingreso
     */
    public static JournalEntry forDeposit(MoneyDeposited event) {
        Objects.requireNonNull(event, "El evento del ingreso es obligatorio");
        return post(new JournalSource(JournalSource.Kind.DEPOSIT, event.transactionId()), event.accountId(),
                event.occurredOn(), List.of(
                        JournalLine.debit(LedgerAccount.CASH, event.amount()),
                        JournalLine.credit(LedgerAccount.CUSTOMER_DEPOSITS, event.amount())));
    }

    /**
     * El asiento de una retirada aprobada (R42): lo inverso de un ingreso. La fuente es el movimiento.
     *
     * @param event el evento de la retirada
     * @return el asiento de la retirada
     */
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
     *
     * @param event el evento del cambio de divisa
     * @return el asiento del cambio de divisa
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
     * El asiento de una revalorización (R45): lleva la posición en una divisa, que vale {@code bookedValue} en euros, al
     * valor de su saldo en divisa al tipo del día, redondeado a céntimos (R12). Una ganancia es debe en la posición y haber
     * en ganancias no realizadas; una pérdida, debe en pérdidas no realizadas y haber en la posición. La línea de la
     * posición no lleva importe en divisa: cambia el valor en euros, no las libras que se tienen. Su fuente es la de la
     * revalorización (divisa y fecha del tipo): no se revaloriza dos veces con el mismo tipo (R46).
     *
     * @param revaluation    la revalorización que se asienta, con su divisa, su tipo y su fecha
     * @param foreignBalance el saldo de la posición en la divisa revalorizada
     * @param bookedValue    lo que vale ese saldo en el libro, en euros
     * @param bookedAt       el instante en que se asienta
     * @return el asiento, o vacío si no hay diferencia
     * @throws CurrencyMismatchException si el saldo no está en la divisa de la revalorización o el valor no está en euros
     */
    public static Optional<JournalEntry> forRevaluation(Revaluation revaluation, MonetaryAmount foreignBalance,
                                                        MonetaryAmount bookedValue, Instant bookedAt) {
        Objects.requireNonNull(revaluation, "La revalorización es obligatoria");
        Objects.requireNonNull(foreignBalance, "El saldo en divisa es obligatorio");
        Objects.requireNonNull(bookedValue, "El valor asentado es obligatorio");
        Objects.requireNonNull(bookedAt, "La fecha del asiento es obligatoria");
        MonetaryAmount difference = revaluation.valueOf(foreignBalance).subtract(bookedValue);
        if (difference.amount().signum() == 0) {
            return Optional.empty();
        }
        boolean gain = difference.isPositive();
        MonetaryAmount amount = gain ? difference : MonetaryAmount.zero(JournalLine.LEDGER_CURRENCY).subtract(difference);
        List<JournalLine> lines = gain
                ? List.of(JournalLine.debit(LedgerAccount.FOREIGN_CURRENCY_POSITION, amount),
                        JournalLine.credit(LedgerAccount.UNREALIZED_FX_GAINS, amount))
                : List.of(JournalLine.debit(LedgerAccount.UNREALIZED_FX_LOSSES, amount),
                        JournalLine.credit(LedgerAccount.FOREIGN_CURRENCY_POSITION, amount));
        return Optional.of(new JournalEntry(UUID.randomUUID(), revaluation.source(), Optional.empty(), bookedAt, lines,
                Optional.empty(), Optional.empty(), Optional.of(revaluation)));
    }

    /**
     * Reconstruye un asiento ya guardado. Solo la usan los adaptadores de persistencia: comprueba que lo guardado cumple
     * R38 y tiene la forma de su fuente (la revalorización, solo en un asiento de revalorización), o R43 si es manual.
     *
     * @param id              el id del asiento guardado
     * @param source          la fuente del asiento guardado
     * @param customerAccount la cuenta corriente del cliente, si la hay
     * @param bookedAt        el instante en que se asentó
     * @param lines           los apuntes guardados
     * @param reason          el motivo, solo en un asiento manual o una anulación
     * @param postedBy        quien lo asentó, solo en un asiento manual o una anulación
     * @param revaluation     la revalorización, solo en un asiento de revalorización
     * @return el asiento reconstituido
     * @throws IllegalStateException si lo guardado no cumple R38 ni R43
     */
    public static JournalEntry reconstitute(UUID id, JournalSource source, Optional<UUID> customerAccount,
                                            Instant bookedAt, List<JournalLine> lines, Optional<String> reason,
                                            Optional<String> postedBy, Optional<Revaluation> revaluation) {
        try {
            return new JournalEntry(id, source, customerAccount, bookedAt, lines, reason, postedBy, revaluation);
        } catch (IllegalArgumentException | InvalidJournalEntryException incoherent) {
            throw new IllegalStateException("El asiento guardado %s no cumple R38 ni R43: %s"
                    .formatted(id, incoherent.getMessage()), incoherent);
        }
    }

    /**
     * Reconstruye un asiento guardado que no es una revalorización: ver la sobrecarga con la revalorización.
     *
     * @param id              el id del asiento guardado
     * @param source          la fuente del asiento guardado
     * @param customerAccount la cuenta corriente del cliente, si la hay
     * @param bookedAt        el instante en que se asentó
     * @param lines           los apuntes guardados
     * @param reason          el motivo, solo en un asiento manual o una anulación
     * @param postedBy        quien lo asentó, solo en un asiento manual o una anulación
     * @return el asiento reconstituido
     */
    public static JournalEntry reconstitute(UUID id, JournalSource source, Optional<UUID> customerAccount,
                                            Instant bookedAt, List<JournalLine> lines, Optional<String> reason,
                                            Optional<String> postedBy) {
        return reconstitute(id, source, customerAccount, bookedAt, lines, reason, postedBy, Optional.empty());
    }

    /**
     * Anula este asiento manual (R44) con un asiento nuevo: las mismas líneas, en el mismo orden y en el lado contrario,
     * con su motivo y su autor. Su fuente es (REVERSAL, id de este asiento), única en el libro: un asiento no se anula
     * dos veces. Este asiento no cambia.
     *
     * @param reason   el motivo de la anulación
     * @param postedBy el usuario del administrador que anula
     * @param bookedAt el instante de la anulación
     * @return el asiento de anulación; este asiento no cambia
     * @throws EntryNotReversibleException  si este asiento no es manual (un suceso del banco o una anulación)
     * @throws InvalidJournalEntryException si el motivo está en blanco o pasa de 500 caracteres
     * @throws IllegalArgumentException     si {@code bookedAt} es anterior al instante de este asiento
     */
    public JournalEntry reverse(String reason, String postedBy, Instant bookedAt) {
        if (source.kind() != JournalSource.Kind.MANUAL) {
            throw EntryNotReversibleException.notManual(id);
        }
        Objects.requireNonNull(postedBy, "Quien anula es obligatorio");
        if (Objects.requireNonNull(bookedAt, "El instante de la anulación es obligatorio").isBefore(this.bookedAt)) {
            throw new IllegalArgumentException("La anulación de %s no puede asentarse antes que el asiento".formatted(id));
        }
        return new JournalEntry(UUID.randomUUID(), new JournalSource(JournalSource.Kind.REVERSAL, id), Optional.empty(),
                bookedAt, lines.stream().map(JournalLine::opposite).toList(),
                Optional.of(Objects.requireNonNull(reason, "El motivo de la anulación es obligatorio")),
                Optional.of(postedBy), Optional.empty());
    }

    /**
     * Identificador del asiento. Lo asigna el dominio al asentarlo y no cambia.
     *
     * @return el id del asiento
     */
    public UUID id() {
        return id;
    }

    /**
     * El origen del asiento: el suceso que lo produce. Es único en el libro mayor: no se asienta dos veces.
     *
     * @return el origen del asiento
     */
    public JournalSource source() {
        return source;
    }

    /**
     * La cuenta corriente del cliente a la que se refiere el suceso; vacía en un asiento manual o una anulación.
     *
     * @return el id de esa cuenta corriente, o vacío si no hay ninguna
     */
    public Optional<UUID> customerAccount() {
        return customerAccount;
    }

    /**
     * La revalorización que asienta (divisa, tipo y fecha del tipo); solo en un asiento de revalorización (#261).
     *
     * @return la revalorización, o vacío si el asiento no es de revalorización
     */
    public Optional<Revaluation> revaluation() {
        return revaluation;
    }

    /**
     * Por qué se asentó; solo en un asiento manual o una anulación.
     *
     * @return el motivo, o vacío si el asiento no es manual ni una anulación
     */
    public Optional<String> reason() {
        return reason;
    }

    /**
     * El usuario del administrador que lo asentó; solo en un asiento manual o una anulación.
     *
     * @return el usuario que lo asentó, o vacío si el asiento no es manual ni una anulación
     */
    public Optional<String> postedBy() {
        return postedBy;
    }

    /**
     * El instante en que el suceso se asienta en el libro mayor.
     *
     * @return el instante en que se asentó
     */
    public Instant bookedAt() {
        return bookedAt;
    }

    /**
     * Los apuntes del asiento, al debe y al haber.
     *
     * @return los apuntes del asiento
     */
    public List<JournalLine> lines() {
        return lines;
    }

    /**
     * La suma del debe.
     *
     * @return el total del debe, en euros
     */
    public MonetaryAmount debits() {
        return total(EntrySide.DEBIT);
    }

    /**
     * La suma del haber.
     *
     * @return el total del haber, en euros
     */
    public MonetaryAmount credits() {
        return total(EntrySide.CREDIT);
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
