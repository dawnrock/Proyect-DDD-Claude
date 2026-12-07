package com.dawnrock.ddd.application;

import java.math.BigDecimal;
import java.util.Objects;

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
 */
public record CurrencyLedgerTotals(String currency, BigDecimal amountIn, BigDecimal amountOut, BigDecimal ledgerValue,
                                   BigDecimal marginEarned, long operations) {

    public CurrencyLedgerTotals {
        Objects.requireNonNull(currency, "currency");
        Objects.requireNonNull(amountIn, "amountIn");
        Objects.requireNonNull(amountOut, "amountOut");
        Objects.requireNonNull(ledgerValue, "ledgerValue");
        Objects.requireNonNull(marginEarned, "marginEarned");
    }
}
