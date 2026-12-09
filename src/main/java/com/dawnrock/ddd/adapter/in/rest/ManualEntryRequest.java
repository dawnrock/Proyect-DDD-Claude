package com.dawnrock.ddd.adapter.in.rest;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import tools.jackson.databind.annotation.JsonDeserialize;

import com.dawnrock.ddd.application.ManualLineCommand;
import com.dawnrock.ddd.application.PostManualEntryCommand;

/**
 * Cuerpo de {@code POST /api/bank/general-ledger/entries} (esquema {@code ManualJournalEntryRequest} del OpenAPI, #260).
 * Bean Validation comprueba el formato (400 con un mensaje por campo); lo que depende del asiento entero (que cuadre,
 * al menos dos líneas, el importe en divisa solo en la posición) es del dominio (422). Un importe en divisa sin divisa, o
 * una divisa que no existe, los rechaza el command (400).
 *
 * @param reason por qué se asienta; obligatorio y con longitud máxima
 * @param lines  las líneas; como mucho {@link PostManualEntryCommand#MAX_LINES}
 */
public record ManualEntryRequest(
        @NotBlank(message = "{validation.journal-entry.reason}")
        @Size(max = PostManualEntryCommand.MAX_REASON_LENGTH, message = "{validation.journal-entry.reason}")
        @JsonDeserialize(using = TextOnlyDeserializer.class)
        String reason,

        @NotNull(message = "{validation.required}")
        @Size(max = PostManualEntryCommand.MAX_LINES, message = "{validation.journal-entry.lines-max}")
        @Valid
        List<@NotNull(message = "{validation.required}") @Valid Line> lines) {

    /**
     * Copia las líneas sin rechazar un elemento nulo ({@code List.copyOf} lo haría con un {@code NullPointerException}, un
     * 500): Bean Validation lo rechaza después con un 400.
     */
    public ManualEntryRequest {
        lines = lines == null ? null : Collections.unmodifiableList(new ArrayList<>(lines));
    }

    /**
     * Una línea del cuerpo (esquema {@code ManualJournalLineRequest}).
     *
     * @param account         cuenta contable
     * @param side            {@code DEBIT} o {@code CREDIT}
     * @param amount          importe en euros
     * @param foreignAmount   importe en divisa; solo en la posición en divisa
     * @param foreignCurrency divisa del importe en divisa (ISO 4217)
     */
    public record Line(
            @NotNull(message = "{validation.journal-entry.account}")
            @Pattern(regexp = "CASH|FOREIGN_CURRENCY_POSITION|FX_INCOME|OPERATING_EXPENSES|BANK_EQUITY",
                    message = "{validation.journal-entry.account}")
            String account,

            @NotNull(message = "{validation.journal-entry.side}")
            @Pattern(regexp = "DEBIT|CREDIT", message = "{validation.journal-entry.side}")
            String side,

            @NotNull(message = "{validation.amount.required}")
            @DecimalMin(value = "0.005", message = "{validation.amount.positive}")
            @DecimalMax(value = "999999999.99", message = "{validation.amount.max}")
            BigDecimal amount,

            @Positive(message = "{validation.journal-entry.foreign-amount}")
            @DecimalMax(value = "999999999.99", message = "{validation.journal-entry.foreign-amount}")
            BigDecimal foreignAmount,

            @Pattern(regexp = "[A-Z]{3}", message = "{validation.currency.iso-format}")
            String foreignCurrency) {

        ManualLineCommand toCommand() {
            return new ManualLineCommand(account, side, amount, Optional.ofNullable(foreignAmount),
                    Optional.ofNullable(foreignCurrency));
        }
    }

    PostManualEntryCommand toCommand() {
        return new PostManualEntryCommand(reason, lines.stream().map(Line::toCommand).toList());
    }
}
