package com.dawnrock.ddd.adapter.in.rest;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonPropertyOrder;

/**
 * Respuesta REST con una cotización de cambio (esquema {@code CurrencyQuote} del OpenAPI, #257). El orden de los campos
 * es el del contrato, no el alfabético.
 *
 * @param id               identificador de la cotización
 * @param accountId        cuenta para la que se cotiza
 * @param originalAmount   importe que entrega el cliente, en su divisa de origen
 * @param originalCurrency divisa de origen del importe
 * @param convertedAmount  importe que recibe el cliente, en la divisa de la cuenta
 * @param accountCurrency  divisa de la cuenta
 * @param marketRate       tipo de mercado, sin margen
 * @param margin           margen del banco sobre el tipo de mercado, como fracción
 * @param appliedRate      tipo aplicado al cliente, con el margen descontado
 * @param rateDate         fecha del tipo de mercado
 * @param quotedAt         instante en que se cotizó
 * @param expiresAt        instante a partir del cual la cotización caduca
 */
@JsonPropertyOrder({"id", "accountId", "originalAmount", "originalCurrency", "convertedAmount", "accountCurrency",
        "marketRate", "margin", "appliedRate", "rateDate", "quotedAt", "expiresAt"})
public record CurrencyQuoteResponse(UUID id, UUID accountId, BigDecimal originalAmount, String originalCurrency,
                                    BigDecimal convertedAmount, String accountCurrency, BigDecimal marketRate,
                                    BigDecimal margin, BigDecimal appliedRate, LocalDate rateDate, Instant quotedAt,
                                    Instant expiresAt) {

    /**
     * Valida que ningún componente sea nulo.
     *
     * @param id               identificador de la cotización
     * @param accountId        cuenta para la que se cotiza
     * @param originalAmount   importe que entrega el cliente, en su divisa de origen
     * @param originalCurrency divisa de origen del importe
     * @param convertedAmount  importe que recibe el cliente, en la divisa de la cuenta
     * @param accountCurrency  divisa de la cuenta
     * @param marketRate       tipo de mercado, sin margen
     * @param margin           margen del banco sobre el tipo de mercado, como fracción
     * @param appliedRate      tipo aplicado al cliente, con el margen descontado
     * @param rateDate         fecha del tipo de mercado
     * @param quotedAt         instante en que se cotizó
     * @param expiresAt        instante a partir del cual la cotización caduca
     */
    public CurrencyQuoteResponse {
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
