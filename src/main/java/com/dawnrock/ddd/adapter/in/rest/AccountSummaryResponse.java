package com.dawnrock.ddd.adapter.in.rest;

import java.math.BigDecimal;
import java.util.Objects;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonPropertyOrder;

/**
 * Respuesta REST con el resumen de una cuenta (esquema {@code AccountSummary} del OpenAPI). Los campos van en orden
 * alfabético, como los escribía Immutables (#219): en un record mandaría el orden de sus componentes.
 *
 * @param id            identificador de la cuenta
 * @param accountNumber IBAN de la cuenta
 * @param holderName    nombre del titular
 * @param segment       {@code RETAIL} o {@code HIGH_NET_WORTH}: el segmento que ha calculado la factoría
 * @param balance       saldo disponible de la cuenta, en su divisa
 * @param currency      divisa de la cuenta
 */
@JsonPropertyOrder({"accountNumber", "balance", "currency", "holderName", "id", "segment"})
public record AccountSummaryResponse(UUID id, String accountNumber, String holderName, String segment,
                                     BigDecimal balance, String currency) {

    /**
     * Valida que ningún componente sea nulo.
     *
     * @param id            identificador de la cuenta
     * @param accountNumber IBAN de la cuenta
     * @param holderName    nombre del titular
     * @param segment       segmento de cliente de la cuenta
     * @param balance       saldo disponible de la cuenta, en su divisa
     * @param currency      divisa de la cuenta
     */
    public AccountSummaryResponse {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(accountNumber, "accountNumber");
        Objects.requireNonNull(holderName, "holderName");
        Objects.requireNonNull(segment, "segment");
        Objects.requireNonNull(balance, "balance");
        Objects.requireNonNull(currency, "currency");
    }
}
