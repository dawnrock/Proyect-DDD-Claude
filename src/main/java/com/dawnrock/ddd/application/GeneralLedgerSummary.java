package com.dawnrock.ddd.application;

import java.util.List;
import java.util.Objects;

/**
 * El libro mayor tal como lo ven los adaptadores de entrada (#259).
 *
 * @param ledgerCurrency divisa en la que se lleva el libro (ISO 4217; hoy, {@code EUR})
 * @param currencies     una fila por divisa: primero la del libro y después las demás por código; vacía si no hay
 *                       asientos
 * @param total          el total del libro
 */
public record GeneralLedgerSummary(String ledgerCurrency, List<CurrencyLedgerTotals> currencies, LedgerTotals total) {

    /**
     * Valida la divisa del libro y el total, y copia la lista de filas.
     *
     * @param ledgerCurrency divisa en la que se lleva el libro
     * @param currencies     filas por divisa
     * @param total          total del libro
     */
    public GeneralLedgerSummary {
        Objects.requireNonNull(ledgerCurrency, "ledgerCurrency");
        Objects.requireNonNull(total, "total");
        currencies = List.copyOf(Objects.requireNonNull(currencies, "currencies"));
    }
}
