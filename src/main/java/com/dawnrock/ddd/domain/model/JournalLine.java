package com.dawnrock.ddd.domain.model;

import java.util.Currency;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Una línea de asiento (#259): una cuenta contable, el lado (debe o haber) y un importe positivo en la divisa del libro
 * (el euro). La línea de la posición en divisa guarda además el importe en la divisa extranjera, de donde salen los
 * totales por divisa.
 *
 * @param account       cuenta contable
 * @param side          debe o haber
 * @param amount        importe positivo en euros
 * @param foreignAmount importe en la divisa extranjera, positivo y no en euros; solo en la posición en divisa
 */
public record JournalLine(LedgerAccount account, EntrySide side, MonetaryAmount amount,
                          Optional<MonetaryAmount> foreignAmount) {

    /** La divisa en la que se lleva el libro: la de todas las cuentas corrientes. */
    public static final Currency LEDGER_CURRENCY = Currency.getInstance("EUR");

    /**
     * Valida el importe en euros, que debe ser positivo, y el importe en divisa si lo hay: positivo y no en euros.
     */
    public JournalLine {
        Objects.requireNonNull(account, "La cuenta contable de la línea es obligatoria");
        Objects.requireNonNull(side, "El lado de la línea es obligatorio");
        Objects.requireNonNull(amount, "El importe de la línea es obligatorio");
        Objects.requireNonNull(foreignAmount, "El importe en divisa de la línea es obligatorio (aunque vacío)");
        if (!LEDGER_CURRENCY.equals(amount.currency())) {
            throw new IllegalArgumentException(
                    "El importe de una línea va en la divisa del libro %s: %s".formatted(LEDGER_CURRENCY, amount));
        }
        if (!amount.isPositive()) {
            throw new IllegalArgumentException("El importe de una línea debe ser positivo: " + amount);
        }
        foreignAmount.ifPresent(foreign -> {
            if (foreign.currency().equals(LEDGER_CURRENCY) || !foreign.isPositive()) {
                throw new IllegalArgumentException(
                        "El importe en divisa debe ser positivo y no estar en la divisa del libro: " + foreign);
            }
        });
    }

    /**
     * Línea al debe.
     *
     * @param account la cuenta contable del apunte
     * @param amount  el importe en euros, positivo
     * @return el apunte al debe
     */
    public static JournalLine debit(LedgerAccount account, MonetaryAmount amount) {
        return new JournalLine(account, EntrySide.DEBIT, amount, Optional.empty());
    }

    /**
     * Línea al haber.
     *
     * @param account la cuenta contable del apunte
     * @param amount  el importe en euros, positivo
     * @return el apunte al haber
     */
    public static JournalLine credit(LedgerAccount account, MonetaryAmount amount) {
        return new JournalLine(account, EntrySide.CREDIT, amount, Optional.empty());
    }

    /**
     * Línea al debe que guarda además el importe en la divisa extranjera.
     *
     * @param account       la cuenta contable del apunte
     * @param amount        el importe en euros, positivo
     * @param foreignAmount el importe en la divisa extranjera, positivo
     * @return el apunte al debe, con su importe en divisa
     */
    public static JournalLine debit(LedgerAccount account, MonetaryAmount amount, MonetaryAmount foreignAmount) {
        return new JournalLine(account, EntrySide.DEBIT, amount, Optional.of(foreignAmount));
    }

    /**
     * Línea al haber que guarda además el importe en la divisa extranjera (una salida de la posición en divisa).
     *
     * @param account       la cuenta contable del apunte
     * @param amount        el importe en euros, positivo
     * @param foreignAmount el importe en la divisa extranjera, positivo
     * @return el apunte al haber, con su importe en divisa
     */
    public static JournalLine credit(LedgerAccount account, MonetaryAmount amount, MonetaryAmount foreignAmount) {
        return new JournalLine(account, EntrySide.CREDIT, amount, Optional.of(foreignAmount));
    }

    /**
     * Línea de un asiento manual (#260), al lado y con el importe en divisa que se pidan. Un importe en divisa en la
     * divisa del libro incumple R43.
     *
     * @param account       la cuenta contable del apunte
     * @param side          debe o haber
     * @param amount        el importe en euros, positivo
     * @param foreignAmount el importe en la divisa extranjera, si lo lleva; nunca en euros
     * @return el apunte manual
     * @throws InvalidJournalEntryException si el importe en divisa está en euros
     */
    public static JournalLine manual(LedgerAccount account, EntrySide side, MonetaryAmount amount,
                                     Optional<MonetaryAmount> foreignAmount) {
        Objects.requireNonNull(foreignAmount, "El importe en divisa de la línea es obligatorio (aunque vacío)");
        if (foreignAmount.filter(foreign -> foreign.currency().equals(LEDGER_CURRENCY)).isPresent()) {
            throw InvalidJournalEntryException.foreignAmount();
        }
        return new JournalLine(account, side, amount, foreignAmount);
    }

    /**
     * La misma línea en el lado contrario: así se anula un asiento (R44).
     *
     * @return el apunte en el lado contrario, con el mismo importe
     */
    public JournalLine opposite() {
        return new JournalLine(account, side == EntrySide.DEBIT ? EntrySide.CREDIT : EntrySide.DEBIT, amount,
                foreignAmount);
    }

    /** La suma de las líneas de un lado, en la divisa del libro. */
    static MonetaryAmount total(List<JournalLine> lines, EntrySide side) {
        return lines.stream()
                .filter(line -> line.side() == side)
                .map(JournalLine::amount)
                .reduce(MonetaryAmount.zero(LEDGER_CURRENCY), MonetaryAmount::add);
    }

    /** Si solo las líneas de la posición en divisa llevan importe en divisa, y todas ellas lo llevan. */
    static boolean foreignAmountOnlyOnThePosition(List<JournalLine> lines) {
        return lines.stream().allMatch(line -> line.foreignAmount().isPresent()
                == (line.account() == LedgerAccount.FOREIGN_CURRENCY_POSITION));
    }
}
