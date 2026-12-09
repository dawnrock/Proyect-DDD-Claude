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
 *
 * @param ledgerCurrency divisa en la que se lleva el libro (ISO 4217)
 * @param currencies     una fila por divisa, con sus totales
 * @param total          el total del libro
 */
@JsonPropertyOrder({"currencies", "ledgerCurrency", "total"})
public record GeneralLedgerResponse(String ledgerCurrency, List<CurrencyLedgerTotalsResponse> currencies,
                                    LedgerTotalsResponse total) {

    /**
     * Valida la divisa del libro y el total, y copia la lista de filas.
     *
     * @param ledgerCurrency divisa en la que se lleva el libro
     * @param currencies     filas por divisa
     * @param total          el total del libro
     */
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
     * @param currency            divisa (ISO 4217)
     * @param amountIn            en esa divisa: ingresos (la del libro) o importe recibido en los cambios (otra
     *                            divisa)
     * @param amountOut           en esa divisa: retiradas (la del libro); cero en otra divisa
     * @param ledgerValue         en la divisa del libro: {@code amountIn − amountOut}, o el valor al tipo de mercado
     *                            de cada cambio (otra divisa)
     * @param marginEarned        en la divisa del libro: margen ganado en los cambios; cero en la divisa del libro
     * @param operations          número de asientos de esa divisa
     * @param revaluation         en la divisa del libro: diferencia acumulada de las revalorizaciones (#261); ya está
     *                            dentro de {@code ledgerValue}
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

        /**
         * Valida que la divisa y los importes estén presentes.
         *
         * @param currency            divisa de la fila
         * @param amountIn            importe de entrada, en esa divisa
         * @param amountOut           importe de salida, en esa divisa
         * @param ledgerValue         valor en la divisa del libro
         * @param marginEarned        margen ganado en los cambios, en la divisa del libro
         * @param operations          número de asientos de esa divisa
         * @param revaluation         diferencia acumulada de las revalorizaciones, en la divisa del libro
         * @param lastRevaluationRate tipo de la última revalorización; nulo si no se ha revalorizado
         * @param lastRevaluationDate fecha de ese tipo; nula si no se ha revalorizado
         */
        public CurrencyLedgerTotalsResponse {
            Objects.requireNonNull(currency, "currency");
            Objects.requireNonNull(amountIn, "amountIn");
            Objects.requireNonNull(amountOut, "amountOut");
            Objects.requireNonNull(ledgerValue, "ledgerValue");
            Objects.requireNonNull(marginEarned, "marginEarned");
            Objects.requireNonNull(revaluation, "revaluation");
        }
    }

    /**
     * El total del libro (esquema {@code LedgerTotals}), con {@code reconciled}.
     *
     * @param debits                  suma del debe de todos los asientos
     * @param credits                 suma del haber de todos los asientos
     * @param cash                    saldo de la cuenta de caja
     * @param foreignCurrencyPosition saldo de la posición en divisa, a valor de mercado
     * @param customerDeposits        saldo de los depósitos de clientes
     * @param accountBalances         suma de los saldos de las cuentas corrientes, para la conciliación
     * @param fxIncome                saldo de los ingresos por cambio de divisa, es decir, el margen ganado
     * @param operatingExpenses       saldo de gastos y ajustes, que solo mueven los asientos manuales
     * @param bankEquity              saldo de los fondos propios del banco, que solo mueven los asientos manuales
     * @param unrealizedFxGains       saldo de las ganancias no realizadas por cambio
     * @param unrealizedFxLosses      saldo de las pérdidas no realizadas por cambio
     * @param entries                 número de asientos
     * @param reconciled              si los depósitos de clientes cuadran con la suma de los saldos de las cuentas
     *                                (R42)
     */
    @JsonPropertyOrder({"accountBalances", "bankEquity", "cash", "credits", "customerDeposits", "debits", "entries",
            "foreignCurrencyPosition", "fxIncome", "operatingExpenses", "reconciled", "unrealizedFxGains",
            "unrealizedFxLosses"})
    public record LedgerTotalsResponse(BigDecimal debits, BigDecimal credits, BigDecimal cash,
                                       BigDecimal foreignCurrencyPosition, BigDecimal customerDeposits,
                                       BigDecimal accountBalances, BigDecimal fxIncome, BigDecimal operatingExpenses,
                                       BigDecimal bankEquity, BigDecimal unrealizedFxGains,
                                       BigDecimal unrealizedFxLosses, long entries, boolean reconciled) {

        /**
         * Valida que ninguno de los saldos sea nulo.
         *
         * @param debits                  suma del debe de todos los asientos
         * @param credits                 suma del haber de todos los asientos
         * @param cash                    saldo de la cuenta de caja
         * @param foreignCurrencyPosition saldo de la posición en divisa, a valor de mercado
         * @param customerDeposits        saldo de los depósitos de clientes
         * @param accountBalances         suma de los saldos de las cuentas corrientes, para la conciliación
         * @param fxIncome                saldo de los ingresos por cambio de divisa, es decir, el margen ganado
         * @param operatingExpenses       saldo de gastos y ajustes, que solo mueven los asientos manuales
         * @param bankEquity              saldo de los fondos propios del banco, que solo mueven los asientos manuales
         * @param unrealizedFxGains       saldo de las ganancias no realizadas por cambio
         * @param unrealizedFxLosses      saldo de las pérdidas no realizadas por cambio
         * @param entries                 número de asientos
         * @param reconciled              si los depósitos de clientes cuadran con la suma de los saldos de las
         *                                cuentas (R42)
         */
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
