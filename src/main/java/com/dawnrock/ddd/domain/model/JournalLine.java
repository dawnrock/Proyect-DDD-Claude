package com.dawnrock.ddd.domain.model;

import java.util.Currency;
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

    /** Línea al debe. */
    public static JournalLine debit(LedgerAccount account, MonetaryAmount amount) {
        return new JournalLine(account, EntrySide.DEBIT, amount, Optional.empty());
    }

    /** Línea al haber. */
    public static JournalLine credit(LedgerAccount account, MonetaryAmount amount) {
        return new JournalLine(account, EntrySide.CREDIT, amount, Optional.empty());
    }

    /** Línea al debe que guarda además el importe en la divisa extranjera. */
    public static JournalLine debit(LedgerAccount account, MonetaryAmount amount, MonetaryAmount foreignAmount) {
        return new JournalLine(account, EntrySide.DEBIT, amount, Optional.of(foreignAmount));
    }
}
