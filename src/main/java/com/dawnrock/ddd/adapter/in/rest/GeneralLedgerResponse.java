package com.dawnrock.ddd.adapter.in.rest;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

import org.jspecify.annotations.Nullable;

import com.fasterxml.jackson.annotation.JsonInclude;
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
                        row.ledgerValue(), row.marginEarned(), row.operations(), row.revaluation(),
                        row.lastRevaluationRate().orElse(null), row.lastRevaluationDate().orElse(null)))
                .toList();
        return new GeneralLedgerResponse(summary.ledgerCurrency(), rows, new LedgerTotalsResponse(
                summary.total().debits(), summary.total().credits(), summary.total().cash(),
                summary.total().foreignCurrencyPosition(), summary.total().customerDeposits(),
                summary.total().accountBalances(), summary.total().fxIncome(), summary.total().operatingExpenses(),
                summary.total().bankEquity(), summary.total().unrealizedFxGains(),
                summary.total().unrealizedFxLosses(), summary.total().entries(), summary.total().reconciled()));
    }

    /**
     * Una fila por divisa (esquema {@code CurrencyLedgerTotals}).
     *
     * @param lastRevaluationRate tipo de la última revalorización (#261); se omite si no se ha revalorizado. Es
     *                            {@code @Nullable} y no {@code Optional} porque Jackson 3 escribe un {@code Optional}
     *                            vacío como {@code null}
     * @param lastRevaluationDate fecha de ese tipo; se omite si no se ha revalorizado
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonPropertyOrder({"amountIn", "amountOut", "currency", "lastRevaluationDate", "lastRevaluationRate", "ledgerValue",
            "marginEarned", "operations", "revaluation"})
    public record CurrencyLedgerTotalsResponse(String currency, BigDecimal amountIn, BigDecimal amountOut,
                                               BigDecimal ledgerValue, BigDecimal marginEarned, long operations,
                                               BigDecimal revaluation, @Nullable BigDecimal lastRevaluationRate,
                                               @Nullable LocalDate lastRevaluationDate) {

        public CurrencyLedgerTotalsResponse {
            Objects.requireNonNull(currency, "currency");
            Objects.requireNonNull(amountIn, "amountIn");
            Objects.requireNonNull(amountOut, "amountOut");
            Objects.requireNonNull(ledgerValue, "ledgerValue");
            Objects.requireNonNull(marginEarned, "marginEarned");
            Objects.requireNonNull(revaluation, "revaluation");
        }
    }

    /** El total del libro (esquema {@code LedgerTotals}), con {@code reconciled}. */
    @JsonPropertyOrder({"accountBalances", "bankEquity", "cash", "credits", "customerDeposits", "debits", "entries",
            "foreignCurrencyPosition", "fxIncome", "operatingExpenses", "reconciled", "unrealizedFxGains",
            "unrealizedFxLosses"})
    public record LedgerTotalsResponse(BigDecimal debits, BigDecimal credits, BigDecimal cash,
                                       BigDecimal foreignCurrencyPosition, BigDecimal customerDeposits,
                                       BigDecimal accountBalances, BigDecimal fxIncome, BigDecimal operatingExpenses,
                                       BigDecimal bankEquity, BigDecimal unrealizedFxGains,
                                       BigDecimal unrealizedFxLosses, long entries, boolean reconciled) {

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
            Objects.requireNonNull(unrealizedFxGains, "unrealizedFxGains");
            Objects.requireNonNull(unrealizedFxLosses, "unrealizedFxLosses");
        }
    }
}
