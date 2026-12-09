package com.dawnrock.ddd.adapter.in.rest;

import java.util.UUID;

import jakarta.validation.constraints.NotNull;

/**
 * Cuerpo de {@code POST /api/accounts/{id}/converted-deposits} (esquema {@code ConvertedDepositRequest} del OpenAPI,
 * #257): la cotización que se acepta. Que exista, sea de la cuenta, no haya caducado ni se haya usado ya lo deciden la
 * aplicación y el dominio (404 o 422).
 *
 * @param quoteId identificador de la cotización que se acepta
 */
public record ConvertedDepositRequest(
        @NotNull(message = "{validation.required}")
        UUID quoteId) {
}
