package com.dawnrock.ddd.adapter.in.rest;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonPropertyOrder;

/**
 * Respuesta REST con el resultado de una transferencia (esquema {@code Transfer} del OpenAPI). Los campos van en orden
 * alfabético, como los escribía Immutables (#219): en un record mandaría el orden de sus componentes.
 *
 * @param sourceAccountId     identificador de la cuenta de origen
 * @param sourceAccountNumber IBAN de la cuenta de origen
 * @param targetAccountNumber IBAN de la cuenta de destino
 * @param amount              importe transferido
 * @param currency            divisa del importe
 * @param occurredOn          instante de la retirada en la cuenta de origen
 * @param status              estado de la transferencia: {@code APPROVED} o {@code REJECTED}
 */
@JsonPropertyOrder({"amount", "currency", "occurredOn", "sourceAccountId", "sourceAccountNumber", "status",
        "targetAccountNumber"})
public record TransferResponse(UUID sourceAccountId, String sourceAccountNumber, String targetAccountNumber,
                               BigDecimal amount, String currency, Instant occurredOn, String status) {

    /**
     * Comprueba que ningún campo del resultado es nulo.
     *
     * @param sourceAccountId     identificador de la cuenta de origen
     * @param sourceAccountNumber IBAN de la cuenta de origen
     * @param targetAccountNumber IBAN de la cuenta de destino
     * @param amount              importe transferido
     * @param currency            divisa del importe
     * @param occurredOn          instante de la retirada en la cuenta de origen
     * @param status              estado de la transferencia
     */
    public TransferResponse {
        Objects.requireNonNull(sourceAccountId, "sourceAccountId");
        Objects.requireNonNull(sourceAccountNumber, "sourceAccountNumber");
        Objects.requireNonNull(targetAccountNumber, "targetAccountNumber");
        Objects.requireNonNull(amount, "amount");
        Objects.requireNonNull(currency, "currency");
        Objects.requireNonNull(occurredOn, "occurredOn");
        Objects.requireNonNull(status, "status");
    }
}
