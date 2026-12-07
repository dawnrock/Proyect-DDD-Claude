package com.dawnrock.ddd.adapter.in.rest;

import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;

import com.fasterxml.jackson.annotation.JsonPropertyOrder;

import com.dawnrock.ddd.application.GeneralLedgerSummary;

/**
 * El libro mayor de {@code GET /api/bank/general-ledger} (esquema {@code GeneralLedger} del OpenAPI, #259). El total lleva
 * {@code reconciled} como componente: Jackson serializa los componentes del record, no sus métodos. Los campos van en
 * orden alfabético, como el resto de respuestas.
 */
@JsonPropertyOrder({"currencies", "ledgerCurrency", "total"})
public record GeneralLedgerResponse(String ledgerCurrency, List<CurrencyLedgerTotalsResponse> currencies,
                                    LedgerTotalsResponse total) {

    public GeneralLedgerResponse {
        Objects.requireNonNull(ledgerCurrency, "ledgerCurrency");
        Objects.requireNonNull(total, "total");
        currencies = List.copyOf(Objects.requireNonNull(currencies, "currencies"));
    }

    /** Traduce la vista de la aplicación a la respuesta de la API. */
    static GeneralLedgerResponse from(GeneralLedgerSummary summary) {
        List<CurrencyLedgerTotalsResponse> rows = summary.currencies().stream()
                .map(row -> new CurrencyLedgerTotalsResponse(row.currency(), row.amountIn(), row.amountOut(),
                        row.ledgerValue(), row.marginEarned(), row.operations()))
                .toList();
        return new GeneralLedgerResponse(summary.ledgerCurrency(), rows, new LedgerTotalsResponse(
                summary.total().debits(), summary.total().credits(), summary.total().cash(),
                summary.total().foreignCurrencyPosition(), summary.total().customerDeposits(),
                summary.total().accountBalances(), summary.total().fxIncome(), summary.total().operatingExpenses(),
                summary.total().bankEquity(), summary.total().entries(),
                summary.total().reconciled()));
    }

    /** Una fila por divisa (esquema {@code CurrencyLedgerTotals}). */
    @JsonPropertyOrder({"amountIn", "amountOut", "currency", "ledgerValue", "marginEarned", "operations"})
    public record CurrencyLedgerTotalsResponse(String currency, BigDecimal amountIn, BigDecimal amountOut,
                                               BigDecimal ledgerValue, BigDecimal marginEarned, long operations) {

        public CurrencyLedgerTotalsResponse {
            Objects.requireNonNull(currency, "currency");
            Objects.requireNonNull(amountIn, "amountIn");
            Objects.requireNonNull(amountOut, "amountOut");
            Objects.requireNonNull(ledgerValue, "ledgerValue");
            Objects.requireNonNull(marginEarned, "marginEarned");
        }
    }

    /** El total del libro (esquema {@code LedgerTotals}), con {@code reconciled}. */
    @JsonPropertyOrder({"accountBalances", "bankEquity", "cash", "credits", "customerDeposits", "debits", "entries",
            "foreignCurrencyPosition", "fxIncome", "operatingExpenses", "reconciled"})
    public record LedgerTotalsResponse(BigDecimal debits, BigDecimal credits, BigDecimal cash,
                                       BigDecimal foreignCurrencyPosition, BigDecimal customerDeposits,
                                       BigDecimal accountBalances, BigDecimal fxIncome, BigDecimal operatingExpenses,
                                       BigDecimal bankEquity, long entries, boolean reconciled) {

        public LedgerTotalsResponse {
            Objects.requireNonNull(debits, "debits");
            Objects.requireNonNull(credits, "credits");
            Objects.requireNonNull(cash, "cash");
            Objects.requireNonNull(foreignCurrencyPosition, "foreignCurrencyPosition");
            Objects.requireNonNull(customerDeposits, "customerDeposits");
            Objects.requireNonNull(accountBalances, "accountBalances");
            Objects.requireNonNull(fxIncome, "fxIncome");
            Objects.requireNonNull(operatingExpenses, "operatingExpenses");
            Objects.requireNonNull(bankEquity, "bankEquity");
        }
    }
}
