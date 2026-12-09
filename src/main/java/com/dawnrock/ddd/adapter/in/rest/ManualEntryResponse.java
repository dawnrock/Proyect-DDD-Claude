package com.dawnrock.ddd.adapter.in.rest;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;

import com.dawnrock.ddd.application.ManualEntrySummary;
import com.dawnrock.ddd.application.ManualLineSummary;

/**
 * Un asiento manual o una anulación (esquema {@code ManualJournalEntry} del OpenAPI, #260). Los campos van en orden
 * alfabético, como el resto de respuestas.
 *
 * @param id         id del asiento
 * @param kind       {@code MANUAL} o {@code REVERSAL}
 * @param bookedAt   cuándo se asentó
 * @param postedBy   usuario del administrador que lo asentó
 * @param reason     por qué se asentó
 * @param lines      sus líneas, en el orden en que se asentaron
 * @param reverses   en una anulación, el id del asiento que anula; se omite si no. Es {@code @Nullable} y no {@code
 *                   Optional} porque Jackson 3 escribe un {@code Optional} vacío como {@code null}
 * @param reversedBy en un asiento manual anulado, el id de su anulación; se omite si no
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonPropertyOrder({"bookedAt", "id", "kind", "lines", "postedBy", "reason", "reversedBy", "reverses"})
public record ManualEntryResponse(UUID id, String kind, Instant bookedAt, String postedBy, String reason,
                                  List<Line> lines, @Nullable UUID reverses, @Nullable UUID reversedBy) {

    /**
     * Valida los campos obligatorios y copia la lista de líneas.
     *
     * @param id         id del asiento
     * @param kind       {@code MANUAL} o {@code REVERSAL}
     * @param bookedAt   cuándo se asentó
     * @param postedBy   usuario del administrador que lo asentó
     * @param reason     por qué se asentó
     * @param lines      sus líneas
     * @param reverses   id del asiento que se anula; nulo si no es una anulación
     * @param reversedBy id de la anulación; nulo si el asiento no está anulado
     */
    public ManualEntryResponse {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(bookedAt, "bookedAt");
        Objects.requireNonNull(postedBy, "postedBy");
        Objects.requireNonNull(reason, "reason");
        lines = List.copyOf(Objects.requireNonNull(lines, "lines"));
    }

    /** Traduce la vista de la aplicación a la respuesta de la API. */
    static ManualEntryResponse from(ManualEntrySummary entry) {
        return new ManualEntryResponse(entry.id(), entry.kind(), entry.bookedAt(), entry.postedBy(), entry.reason(),
                entry.lines().stream().map(Line::from).toList(), entry.reverses().orElse(null),
                entry.reversedBy().orElse(null));
    }

    /**
     * Una línea (esquema {@code ManualJournalLine}); el importe en divisa y su divisa solo en la posición en divisa.
     *
     * @param account         cuenta contable
     * @param side            {@code DEBIT} o {@code CREDIT}
     * @param amount          importe en euros
     * @param foreignAmount   importe en divisa; solo en la posición en divisa
     * @param foreignCurrency divisa del importe en divisa (ISO 4217)
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonPropertyOrder({"account", "amount", "foreignAmount", "foreignCurrency", "side"})
    public record Line(String account, String side, BigDecimal amount, @Nullable BigDecimal foreignAmount,
                       @Nullable String foreignCurrency) {

        /**
         * Valida que la cuenta, el lado y el importe estén presentes.
         *
         * @param account         cuenta contable
         * @param side            {@code DEBIT} o {@code CREDIT}
         * @param amount          importe en euros
         * @param foreignAmount   importe en divisa; nulo si la línea no lleva posición en divisa
         * @param foreignCurrency divisa del importe en divisa; nula si no lo hay
         */
        public Line {
            Objects.requireNonNull(account, "account");
            Objects.requireNonNull(side, "side");
            Objects.requireNonNull(amount, "amount");
        }

        static Line from(ManualLineSummary line) {
            return new Line(line.account(), line.side(), line.amount(), line.foreignAmount().orElse(null),
                    line.foreignCurrency().orElse(null));
        }
    }
}
