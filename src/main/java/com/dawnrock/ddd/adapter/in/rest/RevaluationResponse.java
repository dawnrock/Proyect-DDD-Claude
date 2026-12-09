package com.dawnrock.ddd.adapter.in.rest;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

import org.jspecify.annotations.Nullable;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;

import com.dawnrock.ddd.application.CurrencyRevaluation;
import com.dawnrock.ddd.application.RevaluationResult;

/**
 * Lo que ha hecho una pasada de revalorización (esquema {@code RevaluationResult} del OpenAPI, #261): una fila por divisa
 * con posición. Los campos van en orden alfabético, como el resto de respuestas.
 *
 * @param currencies una fila por divisa con posición
 */
@JsonPropertyOrder({"currencies"})
public record RevaluationResponse(List<CurrencyRevaluationResponse> currencies) {

    /**
     * Copia la lista de divisas, que no puede ser nula.
     *
     * @param currencies una fila por divisa de la pasada
     */
    public RevaluationResponse {
        currencies = List.copyOf(Objects.requireNonNull(currencies, "currencies"));
    }

    /** Traduce la vista de la aplicación a la respuesta de la API. */
    static RevaluationResponse from(RevaluationResult result) {
        return new RevaluationResponse(result.currencies().stream().map(CurrencyRevaluationResponse::from).toList());
    }

    /**
     * Una divisa de la pasada (esquema {@code CurrencyRevaluation}).
     *
     * @param currency   divisa (ISO 4217)
     * @param rate       tipo del día; se omite si el proveedor no publica el par. Es {@code @Nullable} y no {@code
     *                   Optional} porque Jackson 3 escribe un {@code Optional} vacío como {@code null}
     * @param rateDate   fecha del tipo; se omite si no hay tipo
     * @param difference en euros: lo asentado en esta pasada; positivo si es una ganancia y negativo si es una
     *                   pérdida
     * @param status     estado de la revalorización: {@code BOOKED} (asentada), {@code UNCHANGED} (sin diferencia),
     *                   {@code ALREADY_REVALUED} (ya revalorizada con el tipo de esa fecha) o {@code NO_RATE} (el
     *                   proveedor no publica el par)
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonPropertyOrder({"currency", "difference", "rate", "rateDate", "status"})
    public record CurrencyRevaluationResponse(String currency, @Nullable BigDecimal rate, @Nullable LocalDate rateDate,
                                              BigDecimal difference, String status) {

        /**
         * Valida que la divisa, la diferencia y el estado estén presentes.
         *
         * @param currency   divisa (ISO 4217)
         * @param rate       tipo del día; nulo si el proveedor no publica el par
         * @param rateDate   fecha del tipo; nula si no hay tipo
         * @param difference diferencia asentada en esta pasada, en euros
         * @param status     estado de la revalorización
         */
        public CurrencyRevaluationResponse {
            Objects.requireNonNull(currency, "currency");
            Objects.requireNonNull(difference, "difference");
            Objects.requireNonNull(status, "status");
        }

        static CurrencyRevaluationResponse from(CurrencyRevaluation revaluation) {
            return new CurrencyRevaluationResponse(revaluation.currency(), revaluation.rate().orElse(null),
                    revaluation.rateDate().orElse(null), revaluation.difference(), revaluation.status());
        }
    }
}
