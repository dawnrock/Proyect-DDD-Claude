package com.dawnrock.ddd.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Objects;
import java.util.Optional;

/**
 * Totales del libro mayor en una divisa (#259).
 *
 * <p>En la divisa del libro: lo ingresado y lo retirado de las cuentas de los clientes (también las transferencias y
 * los ingresos convertidos), y su diferencia. En otra divisa: lo recibido en los cambios, su valor al tipo de mercado y
 * el margen ganado.
 *
 * @param currency     divisa (ISO 4217)
 * @param amountIn     en esa divisa: ingresos (la del libro) o importe recibido en los cambios (otra divisa)
 * @param amountOut    en esa divisa: retiradas (la del libro); cero en otra divisa
 * @param ledgerValue  en la divisa del libro: {@code amountIn − amountOut} (la del libro) o el valor al tipo de mercado
 *                     del día de cada cambio (otra divisa)
 * @param marginEarned en la divisa del libro: margen ganado en los cambios; cero en la divisa del libro
 * @param operations   número de asientos de esa divisa
 * @param revaluation  en la divisa del libro: diferencia acumulada de las revalorizaciones de esa divisa (#261), positiva
 *                     si se ha ganado; cero en la divisa del libro y en una divisa sin revalorizar. Ya está dentro de
 *                     {@code ledgerValue}
 * @param lastRevaluationRate tipo de la última revalorización (euros por unidad de esa divisa); vacío si no se ha
 *                     revalorizado
 * @param lastRevaluationDate fecha del tipo de la última revalorización; vacía si no se ha revalorizado
 */
public record CurrencyLedgerTotals(String currency, BigDecimal amountIn, BigDecimal amountOut, BigDecimal ledgerValue,
                                   BigDecimal marginEarned, long operations, BigDecimal revaluation,
                                   Optional<BigDecimal> lastRevaluationRate, Optional<LocalDate> lastRevaluationDate) {

    /**
     * Valida que los componentes no sean nulos.
     *
     * @param currency            divisa (ISO 4217)
     * @param amountIn            ingresos o importe recibido en los cambios, en esa divisa
     * @param amountOut           retiradas, en esa divisa
     * @param ledgerValue         valor en la divisa del libro
     * @param marginEarned        margen ganado en los cambios, en la divisa del libro
     * @param operations          número de asientos de esa divisa
     * @param revaluation         diferencia acumulada de las revalorizaciones, en la divisa del libro
     * @param lastRevaluationRate tipo de la última revalorización; vacío si no se ha revalorizado
     * @param lastRevaluationDate fecha de ese tipo; vacía si no se ha revalorizado
     */
    public CurrencyLedgerTotals {
        Objects.requireNonNull(currency, "currency");
        Objects.requireNonNull(amountIn, "amountIn");
        Objects.requireNonNull(amountOut, "amountOut");
        Objects.requireNonNull(ledgerValue, "ledgerValue");
        Objects.requireNonNull(marginEarned, "marginEarned");
        Objects.requireNonNull(revaluation, "revaluation");
        Objects.requireNonNull(lastRevaluationRate, "lastRevaluationRate");
        Objects.requireNonNull(lastRevaluationDate, "lastRevaluationDate");
    }

    /**
     * Una divisa sin revalorizar (#261): la revalorización es cero y no hay tipo ni fecha.
     *
     * @param currency     divisa (ISO 4217)
     * @param amountIn     en esa divisa: ingresos o importe recibido en los cambios
     * @param amountOut    en esa divisa: retiradas
     * @param ledgerValue  en la divisa del libro: valor del saldo de esa divisa
     * @param marginEarned en la divisa del libro: margen ganado en los cambios
     * @param operations   número de asientos de esa divisa
     */
    public CurrencyLedgerTotals(String currency, BigDecimal amountIn, BigDecimal amountOut, BigDecimal ledgerValue,
                                BigDecimal marginEarned, long operations) {
        this(currency, amountIn, amountOut, ledgerValue, marginEarned, operations, BigDecimal.ZERO, Optional.empty(),
                Optional.empty());
    }
}
