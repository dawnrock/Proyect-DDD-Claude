package com.dawnrock.ddd.application;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

/**
 * Una cotización de cambio de divisa, tal como la ven los adaptadores de entrada (#257).
 *
 * @param id               identificador de la cotización, con el que se canjea
 * @param accountId        cuenta para la que se emitió
 * @param originalAmount   importe en la divisa de origen, redondeado a sus decimales
 * @param originalCurrency divisa de origen (ISO 4217)
 * @param convertedAmount  importe que se ingresará, en la divisa de la cuenta y redondeado a sus decimales (R12)
 * @param accountCurrency  divisa de la cuenta
 * @param marketRate       tipo de mercado del proveedor: unidades de la divisa de la cuenta por unidad de origen
 * @param margin           margen del banco como fracción ({@code 0.005} es un 0,5 %)
 * @param appliedRate      tipo aplicado = tipo de mercado × (1 − margen), con 8 decimales
 * @param rateDate         día del tipo de mercado (los del BCE son diarios)
 * @param quotedAt         momento de la cotización
 * @param expiresAt        caducidad: a partir de este instante ya no se puede usar (R35)
 */
public record CurrencyQuoteSummary(UUID id, UUID accountId, BigDecimal originalAmount, String originalCurrency,
                                   BigDecimal convertedAmount, String accountCurrency, BigDecimal marketRate,
                                   BigDecimal margin, BigDecimal appliedRate, LocalDate rateDate, Instant quotedAt,
                                   Instant expiresAt) {

    /**
     * Valida que los componentes no sean nulos.
     *
     * @param id                identificador de la cotización
     * @param accountId         cuenta a la que se ingresará
     * @param originalAmount    importe en la divisa de origen
     * @param originalCurrency  divisa de origen
     * @param convertedAmount   importe convertido en la divisa de la cuenta
     * @param accountCurrency   divisa de la cuenta
     * @param marketRate        tipo de mercado del proveedor
     * @param margin            margen del banco
     * @param appliedRate       tipo aplicado
     * @param rateDate          día del tipo de mercado
     * @param quotedAt          momento de la cotización
     * @param expiresAt         caducidad de la cotización
     */
    public CurrencyQuoteSummary {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(accountId, "accountId");
        Objects.requireNonNull(originalAmount, "originalAmount");
        Objects.requireNonNull(originalCurrency, "originalCurrency");
        Objects.requireNonNull(convertedAmount, "convertedAmount");
        Objects.requireNonNull(accountCurrency, "accountCurrency");
        Objects.requireNonNull(marketRate, "marketRate");
        Objects.requireNonNull(margin, "margin");
        Objects.requireNonNull(appliedRate, "appliedRate");
        Objects.requireNonNull(rateDate, "rateDate");
        Objects.requireNonNull(quotedAt, "quotedAt");
        Objects.requireNonNull(expiresAt, "expiresAt");
    }
}
