package com.dawnrock.ddd.application;

import java.math.BigDecimal;
import java.util.Objects;
import java.util.Optional;

/**
 * Una línea de un asiento manual o de una anulación, tal como la ven los adaptadores de entrada (#260).
 *
 * @param account         cuenta contable: una de {@link ManualLineCommand#ACCOUNTS}
 * @param side            {@code DEBIT} o {@code CREDIT}
 * @param amount          importe en la divisa del libro (EUR)
 * @param foreignAmount   importe en divisa, solo en una línea de la posición en divisa
 * @param foreignCurrency divisa de {@code foreignAmount} (ISO 4217)
 */
public record ManualLineSummary(String account, String side, BigDecimal amount, Optional<BigDecimal> foreignAmount,
                                Optional<String> foreignCurrency) {

    /**
     * Valida que todos los componentes estén presentes.
     */
    public ManualLineSummary {
        Objects.requireNonNull(account, "account");
        Objects.requireNonNull(side, "side");
        Objects.requireNonNull(amount, "amount");
        Objects.requireNonNull(foreignAmount, "foreignAmount");
        Objects.requireNonNull(foreignCurrency, "foreignCurrency");
    }
}
