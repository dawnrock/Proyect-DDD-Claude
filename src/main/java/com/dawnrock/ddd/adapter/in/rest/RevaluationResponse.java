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
 */
@JsonPropertyOrder({"currencies"})
public record RevaluationResponse(List<CurrencyRevaluationResponse> currencies) {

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
     * @param rate     tipo del día; se omite si el proveedor no publica el par. Es {@code @Nullable} y no
     *                 {@code Optional} porque Jackson 3 escribe un {@code Optional} vacío como {@code null}
     * @param rateDate fecha del tipo; se omite si no hay tipo
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonPropertyOrder({"currency", "difference", "rate", "rateDate", "status"})
    public record CurrencyRevaluationResponse(String currency, @Nullable BigDecimal rate, @Nullable LocalDate rateDate,
                                              BigDecimal difference, String status) {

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
