package com.dawnrock.ddd.domain.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Currency;
import java.util.Objects;

/**
 * Importe: una cantidad en una divisa. Es inmutable y se normaliza a los decimales de su divisa (R12, R13).
 *
 * @param amount   cantidad, redondeada a los decimales de la divisa
 * @param currency divisa del importe
 */
public record MonetaryAmount(BigDecimal amount, Currency currency) {

    private static final Currency EURO = Currency.getInstance("EUR");

    /** Comprueba que hay importe y divisa, y redondea el importe a los decimales de la divisa. */
    public MonetaryAmount {
        Objects.requireNonNull(amount, "El importe es obligatorio");
        Objects.requireNonNull(currency, "La divisa es obligatoria");
        amount = amount.setScale(currency.getDefaultFractionDigits(), RoundingMode.HALF_UP);
    }

    /**
     * Crea un importe en euros a partir de su valor escrito, p. ej. {@code "100.00"}.
     *
     * @param amount valor en euros, escrito
     * @return el importe en euros
     */
    public static MonetaryAmount euros(String amount) {
        return new MonetaryAmount(new BigDecimal(amount), EURO);
    }

    /**
     * Importe cero en la divisa indicada.
     *
     * @param currency divisa del importe
     * @return un importe de cero en esa divisa
     */
    public static MonetaryAmount zero(Currency currency) {
        return new MonetaryAmount(BigDecimal.ZERO, currency);
    }

    /**
     * Suma otro importe de la misma divisa y devuelve un importe nuevo. Si las divisas no coinciden, lanza
     * {@code CurrencyMismatchException}.
     *
     * @param other importe que se suma
     * @return la suma, en la misma divisa
     */
    public MonetaryAmount add(MonetaryAmount other) {
        requireSameCurrency(other);
        return new MonetaryAmount(amount.add(other.amount), currency);
    }

    /**
     * Resta otro importe de la misma divisa y devuelve un importe nuevo, que puede ser negativo.
     *
     * @param other importe que se resta
     * @return la diferencia, en la misma divisa
     */
    public MonetaryAmount subtract(MonetaryAmount other) {
        requireSameCurrency(other);
        return new MonetaryAmount(amount.subtract(other.amount), currency);
    }

    /**
     * Si el importe es mayor que cero.
     *
     * @return {@code true} si el importe es positivo
     */
    public boolean isPositive() {
        return amount.signum() > 0;
    }

    /**
     * Si el importe es menor que cero.
     *
     * @return {@code true} si el importe es negativo
     */
    public boolean isNegative() {
        return amount.signum() < 0;
    }

    /**
     * Si el importe es menor que otro de la misma divisa.
     *
     * @param other importe con el que se compara
     * @return {@code true} si este importe es menor
     */
    public boolean isLessThan(MonetaryAmount other) {
        requireSameCurrency(other);
        return amount.compareTo(other.amount) < 0;
    }

    private void requireSameCurrency(MonetaryAmount other) {
        Objects.requireNonNull(other, "El importe de la operación es obligatorio");
        if (!currency.equals(other.currency)) {
            throw new CurrencyMismatchException(currency, other.currency);
        }
    }

    @Override
    public String toString() {
        return amount + " " + currency.getCurrencyCode();
    }
}
