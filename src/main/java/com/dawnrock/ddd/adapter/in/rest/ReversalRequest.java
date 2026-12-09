package com.dawnrock.ddd.adapter.in.rest;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import tools.jackson.databind.annotation.JsonDeserialize;

import com.dawnrock.ddd.application.PostManualEntryCommand;

/**
 * Cuerpo de {@code POST /api/bank/general-ledger/entries/{entryId}/reversal} (esquema {@code ReversalRequest} del
 * OpenAPI, #260): por qué se anula. El asiento lo da la ruta.
 *
 * @param reason por qué se anula el asiento; obligatorio y con longitud máxima
 */
public record ReversalRequest(
        @NotBlank(message = "{validation.journal-entry.reason}")
        @Size(max = PostManualEntryCommand.MAX_REASON_LENGTH, message = "{validation.journal-entry.reason}")
        @JsonDeserialize(using = TextOnlyDeserializer.class)
        String reason) {
}
