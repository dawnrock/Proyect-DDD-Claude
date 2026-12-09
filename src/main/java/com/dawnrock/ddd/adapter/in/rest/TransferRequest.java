package com.dawnrock.ddd.adapter.in.rest;

import java.math.BigDecimal;
import java.util.UUID;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/**
 * Cuerpo de {@code POST /api/transfers} (esquema {@code TransferRequest} del OpenAPI). Es un {@code record} por la
 * misma razón que {@link MovementRequest}. El destino se indica por su número de cuenta (IBAN), no por su id (#50). Que origen y destino coincidan no se valida aquí: es una regla de dominio
 * (422). {@code currency} es opcional ({@code EUR} por defecto).
 *
 * @param sourceAccountId     identificador de la cuenta de origen
 * @param targetAccountNumber IBAN de la cuenta de destino, con o sin espacios
 * @param amount              importe a transferir
 * @param currency            divisa del importe
 */
public record TransferRequest(
        @NotNull(message = "{validation.source-account.required}")
        UUID sourceAccountId,

        @NotBlank(message = "{validation.target-account-number.required}")
        @Pattern(regexp = "^ *[Ee][Ss]( *\\d){22} *$",
                message = "{validation.target-account-number.iban}")
        String targetAccountNumber,

        @NotNull(message = "{validation.amount.required}")
        @DecimalMin(value = "0.005", message = "{validation.amount.positive}")
        @DecimalMax(value = "999999999.99", message = "{validation.amount.max}")
        BigDecimal amount,

        @Pattern(regexp = "[A-Z]{3}", message = "{validation.currency.iso-format}")
        String currency) {
}
