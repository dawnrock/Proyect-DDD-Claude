package com.dawnrock.ddd.domain.model;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.Currency;
import java.util.Objects;

/**
 * Factoría de {@link CurrencyQuote}: cotizar necesita el tipo de mercado, que sale de un puerto de salida
 * ({@link ExchangeRateProvider}), y la política del banco, el margen y la validez, que le entrega {@code config} (el
 * dominio no lee propiedades de Spring).
 *
 * <p>R34: solo se cotiza una divisa distinta de la de la cuenta y que el proveedor publica.
 */
public final class CurrencyQuoteFactory {

    private final ExchangeRateProvider provider;
    private final BigDecimal margin;
    private final Duration validity;

    /**
     * Crea la factoría con el proveedor de tipos de cambio y la política del banco.
     *
     * @param provider proveedor que da el tipo de mercado de cada par
     * @param margin   margen del banco como fracción, desde 0 hasta menos de 1 ({@code 0.005} es un 0,5 %)
     * @param validity cuánto dura una cotización; positiva
     */
    public CurrencyQuoteFactory(ExchangeRateProvider provider, BigDecimal margin, Duration validity) {
        this.provider = Objects.requireNonNull(provider, "El proveedor de tipos de cambio es obligatorio");
        this.margin = Objects.requireNonNull(margin, "El margen es obligatorio");
        this.validity = Objects.requireNonNull(validity, "La validez de la cotización es obligatoria");
        if (margin.signum() < 0 || margin.compareTo(BigDecimal.ONE) >= 0) {
            throw new IllegalArgumentException("El margen debe ser una fracción desde 0 hasta menos de 1: " + margin);
        }
        if (validity.isZero() || validity.isNegative()) {
            throw new IllegalArgumentException("La validez de la cotización debe ser positiva: " + validity);
        }
    }

    /**
     * Cotiza el cambio de {@code original} a la divisa de la cuenta. Con la divisa de la propia cuenta no pregunta al
     * proveedor.
     *
     * @param account  cuenta para la que se cotiza; su divisa es la de destino
     * @param original importe a cotizar, en la divisa de origen
     * @param now      instante de la cotización
     * @return la cotización emitida
     * @throws UnsupportedCurrencyPairException  si el importe está en la divisa de la cuenta o el proveedor no publica el
     *                                           par (R34)
     * @throws ExchangeRateUnavailableException  si el proveedor no puede responder
     */
    public CurrencyQuote quote(CheckingAccount account, MonetaryAmount original, Instant now) {
        Objects.requireNonNull(account, "La cuenta es obligatoria");
        Objects.requireNonNull(original, "El importe a cotizar es obligatorio");
        Objects.requireNonNull(now, "El instante de la cotización es obligatorio");
        Currency accountCurrency = account.currentBalance().currency();
        if (original.currency().equals(accountCurrency)) {
            throw new UnsupportedCurrencyPairException(original.currency(), accountCurrency);
        }
        ExchangeRate marketRate = provider.currentRate(original.currency(), accountCurrency)
                .orElseThrow(() -> new UnsupportedCurrencyPairException(original.currency(), accountCurrency));
        return CurrencyQuote.issue(account.id(), original, marketRate, margin, now, validity);
    }
}
