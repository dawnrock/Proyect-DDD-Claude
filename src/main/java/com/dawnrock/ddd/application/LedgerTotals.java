package com.dawnrock.ddd.application;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * El total del libro mayor (#259), en la divisa del libro. El debe y el haber cuadran siempre (R38); los depósitos de
 * clientes cuadran con la suma de los saldos de las cuentas (R42) salvo durante los segundos en que un movimiento
 * espera en el outbox.
 *
 * @param debits                  suma del debe de todos los asientos
 * @param credits                 suma del haber de todos los asientos
 * @param cash                    saldo de la cuenta de caja
 * @param foreignCurrencyPosition saldo de la posición en divisa (valor al tipo de mercado de cada cambio)
 * @param customerDeposits        saldo de los depósitos de clientes
 * @param accountBalances         suma de los saldos de las cuentas corrientes, para la conciliación (R42)
 * @param fxIncome                saldo de los ingresos por cambio de divisa (el margen ganado)
 * @param operatingExpenses       saldo de gastos y ajustes, que solo mueven los asientos manuales (#260)
 * @param bankEquity              saldo de los fondos propios del banco, que solo mueven los asientos manuales (#260)
 * @param unrealizedFxGains       saldo de las ganancias no realizadas por cambio: solo lo mueven las revalorizaciones (#261)
 * @param unrealizedFxLosses      saldo de las pérdidas no realizadas por cambio: solo lo mueven las revalorizaciones (#261)
 * @param entries                 número de asientos
 */
public record LedgerTotals(BigDecimal debits, BigDecimal credits, BigDecimal cash, BigDecimal foreignCurrencyPosition,
                           BigDecimal customerDeposits, BigDecimal accountBalances, BigDecimal fxIncome,
                           BigDecimal operatingExpenses, BigDecimal bankEquity, BigDecimal unrealizedFxGains,
                           BigDecimal unrealizedFxLosses, long entries) {

    /**
     * Valida que ninguno de los saldos sea nulo.
     */
    public LedgerTotals {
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

    /**
     * Un libro sin revalorizaciones (#261): ganancias y pérdidas no realizadas a cero.
     *
     * @param debits                  suma del debe de todos los asientos
     * @param credits                 suma del haber de todos los asientos
     * @param cash                    saldo de la cuenta de caja
     * @param foreignCurrencyPosition saldo de la posición en divisa
     * @param customerDeposits        saldo de los depósitos de clientes
     * @param accountBalances         suma de los saldos de las cuentas corrientes
     * @param fxIncome                saldo de los ingresos por cambio de divisa
     * @param operatingExpenses       saldo de gastos y ajustes
     * @param bankEquity              saldo de los fondos propios del banco
     * @param entries                 número de asientos
     */
    public LedgerTotals(BigDecimal debits, BigDecimal credits, BigDecimal cash, BigDecimal foreignCurrencyPosition,
                        BigDecimal customerDeposits, BigDecimal accountBalances, BigDecimal fxIncome,
                        BigDecimal operatingExpenses, BigDecimal bankEquity, long entries) {
        this(debits, credits, cash, foreignCurrencyPosition, customerDeposits, accountBalances, fxIncome,
                operatingExpenses, bankEquity, BigDecimal.ZERO, BigDecimal.ZERO, entries);
    }

    /**
     * Si los depósitos de clientes cuadran con la suma de los saldos de las cuentas (R42).
     *
     * @return {@code true} si ambos importes son iguales
     */
    public boolean reconciled() {
        return customerDeposits.compareTo(accountBalances) == 0;
    }
}
