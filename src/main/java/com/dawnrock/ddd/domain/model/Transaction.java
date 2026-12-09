package com.dawnrock.ddd.domain.model;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Movimiento de una cuenta: un ingreso o una retirada, con su importe, su instante y su estado.
 * Solo la cuenta lo crea y lo resuelve.
 */
public final class Transaction {

    private final UUID id;
    private final UUID accountId;
    private final TransactionType type;
    private final MonetaryAmount amount;
    private final Instant occurredOn;
    private final AccountNumber counterpart;
    private final CurrencyConversion conversion;
    private TransactionStatus status;

    private Transaction(UUID accountId, TransactionType type, MonetaryAmount amount, AccountNumber counterpart,
                        CurrencyConversion conversion) {
        this.id = UUID.randomUUID();
        this.accountId = Objects.requireNonNull(accountId, "La cuenta del movimiento es obligatoria");
        this.type = type;
        this.amount = amount;
        this.counterpart = counterpart;
        this.conversion = conversion;
        this.occurredOn = Instant.now();
        this.status = TransactionStatus.PENDING;
    }

    private Transaction(UUID id, UUID accountId, TransactionType type, MonetaryAmount amount, Instant occurredOn,
                        AccountNumber counterpart, TransactionStatus status, CurrencyConversion conversion) {
        this.id = Objects.requireNonNull(id, "El id del movimiento es obligatorio");
        this.accountId = Objects.requireNonNull(accountId, "La cuenta del movimiento es obligatoria");
        this.type = Objects.requireNonNull(type, "El tipo del movimiento es obligatorio");
        this.amount = Objects.requireNonNull(amount, "El importe del movimiento es obligatorio");
        this.occurredOn = Objects.requireNonNull(occurredOn, "La fecha del movimiento es obligatoria");
        this.counterpart = counterpart;
        this.conversion = conversion;
        this.status = Objects.requireNonNull(status, "El estado del movimiento es obligatorio");
        if (!amount.isPositive()) {
            throw new IllegalArgumentException("El importe del movimiento debe ser positivo");
        }
        if (conversion != null && (type != TransactionType.DEPOSIT || !amount.equals(conversion.converted()))) {
            throw new IllegalArgumentException(
                    "Solo un ingreso por el importe convertido puede tener un cambio de divisa");
        }
    }

    /**
     * Reconstruye un movimiento ya guardado, con su identidad, su fecha y su estado (#150). Solo lo usan la cuenta al
     * reconstituirse y los adaptadores de persistencia; un movimiento nuevo nace dentro de la cuenta.
     *
     * @param id          id del movimiento guardado
     * @param accountId   cuenta a la que pertenece
     * @param type        ingreso o retirada
     * @param amount      importe, en la divisa de la cuenta
     * @param occurredOn  instante en que se registró
     * @param counterpart la otra cuenta de una transferencia, o {@code null}
     * @param status      estado en que se guardó
     * @return el movimiento, sin cambio de divisa
     */
    public static Transaction reconstitute(UUID id, UUID accountId, TransactionType type, MonetaryAmount amount,
                                           Instant occurredOn, AccountNumber counterpart, TransactionStatus status) {
        return new Transaction(id, accountId, type, amount, occurredOn, counterpart, status, null);
    }

    /**
     * Como {@link #reconstitute(UUID, UUID, TransactionType, MonetaryAmount, Instant, AccountNumber, TransactionStatus)}
     * para un ingreso convertido (#257, R37): lleva el cambio de divisa, y su importe es el convertido.
     *
     * @param id          id del movimiento guardado
     * @param accountId   cuenta a la que pertenece
     * @param type        ingreso o retirada
     * @param amount      importe, en la divisa de la cuenta
     * @param occurredOn  instante en que se registró
     * @param counterpart la otra cuenta de una transferencia, o {@code null}
     * @param status      estado en que se guardó
     * @param conversion el cambio de divisa, o {@code null} si el movimiento no lo tiene
     * @return el movimiento, con su cambio de divisa si lo tiene
     */
    public static Transaction reconstitute(UUID id, UUID accountId, TransactionType type, MonetaryAmount amount,
                                           Instant occurredOn, AccountNumber counterpart, TransactionStatus status,
                                           CurrencyConversion conversion) {
        return new Transaction(id, accountId, type, amount, occurredOn, counterpart, status, conversion);
    }

    static Transaction deposit(UUID accountId, MonetaryAmount amount) {
        return new Transaction(accountId, TransactionType.DEPOSIT, amount, null, null);
    }

    static Transaction withdrawal(UUID accountId, MonetaryAmount amount) {
        return new Transaction(accountId, TransactionType.WITHDRAWAL, amount, null, null);
    }

    /** Ingreso que llega por una transferencia: guarda la cuenta de origen. */
    static Transaction depositFromTransfer(UUID accountId, MonetaryAmount amount, AccountNumber source) {
        Objects.requireNonNull(source, "La cuenta de origen de la transferencia es obligatoria");
        return new Transaction(accountId, TransactionType.DEPOSIT, amount, source, null);
    }

    /** Ingreso de un importe convertido de otra divisa (#257, R37): el movimiento guarda el cambio. */
    static Transaction convertedDeposit(UUID accountId, CurrencyConversion conversion) {
        Objects.requireNonNull(conversion, "El cambio de divisa es obligatorio");
        return new Transaction(accountId, TransactionType.DEPOSIT, conversion.converted(), null, conversion);
    }

    /** Retirada que sale por una transferencia: guarda la cuenta de destino. */
    static Transaction withdrawalForTransfer(UUID accountId, MonetaryAmount amount, AccountNumber target) {
        Objects.requireNonNull(target, "La cuenta de destino de la transferencia es obligatoria");
        return new Transaction(accountId, TransactionType.WITHDRAWAL, amount, target, null);
    }

    void approve() {
        requirePending();
        this.status = TransactionStatus.APPROVED;
    }

    void reject() {
        requirePending();
        this.status = TransactionStatus.REJECTED;
    }

    /**
     * Si el movimiento está aprobado.
     *
     * @return {@code true} si su estado es {@code APPROVED}
     */
    public boolean isApproved() {
        return status == TransactionStatus.APPROVED;
    }

    /**
     * Si el movimiento está rechazado.
     *
     * @return {@code true} si su estado es {@code REJECTED}
     */
    public boolean isRejected() {
        return status == TransactionStatus.REJECTED;
    }

    /**
     * Identificador del movimiento.
     *
     * @return el id del movimiento
     */
    public UUID id() {
        return id;
    }

    /**
     * Cuenta a la que pertenece el movimiento.
     *
     * @return el id de la cuenta
     */
    public UUID accountId() {
        return accountId;

    }

    /**
     * Tipo del movimiento: ingreso o retirada.
     *
     * @return el tipo del movimiento
     */
    public TransactionType type() {
        return type;
    }

    /**
     * Importe del movimiento, siempre positivo.
     *
     * @return el importe, en la divisa de la cuenta
     */
    public MonetaryAmount amount() {
        return amount;
    }

    /**
     * Instante en que se registró el movimiento.
     *
     * @return el instante del movimiento
     */
    public Instant occurredOn() {
        return occurredOn;
    }

    /**
     * La otra cuenta de la transferencia a la que pertenece el movimiento; vacío en ingresos y retiradas normales.
     *
     * @return la cuenta de la otra parte de la transferencia, si la hay
     */
    public Optional<AccountNumber> counterpart() {
        return Optional.ofNullable(counterpart);
    }

    /**
     * El cambio de divisa de un ingreso convertido (#257, R37): importe y divisa de origen y tipo aplicado; el importe
     * del movimiento es siempre el de la cuenta. Vacío en los demás movimientos.
     *
     * @return el cambio de divisa, si el movimiento es un ingreso convertido
     */
    public Optional<CurrencyConversion> conversion() {
        return Optional.ofNullable(conversion);
    }

    /**
     * Estado del movimiento: pendiente, aprobado o rechazado.
     *
     * @return el estado actual del movimiento
     */
    public TransactionStatus status() {
        return status;
    }

    private void requirePending() {
        if (status != TransactionStatus.PENDING) {
            throw new IllegalStateException(
                    "El movimiento %s ya se resolvió con el estado %s".formatted(id, status));
        }
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof Transaction that)) {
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
        return "%s de %s [%s]".formatted(type, amount, status);
    }
}
