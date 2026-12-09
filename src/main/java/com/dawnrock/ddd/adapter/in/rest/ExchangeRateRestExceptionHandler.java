package com.dawnrock.ddd.adapter.in.rest;

import lombok.extern.slf4j.Slf4j;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import com.dawnrock.ddd.adapter.in.ErrorMessages;
import com.dawnrock.ddd.domain.model.ExchangeRateUnavailableException;

/**
 * Traduce a HTTP el fallo del proveedor de tipos de cambio (#257): 503 con el título {@code Servicio no disponible} y el
 * código {@code error.exchange-rate.unavailable}, sin {@code Retry-After} (el proveedor no da ninguno). No es un
 * {@code DomainException}, así que el 422 genérico de {@link RestExceptionHandler} no lo recoge; va en su propio
 * {@code @RestControllerAdvice} para que aquel no crezca más (acoplamiento de PMD) y comparte con él el formato
 * {@link ProblemDetail} de {@link ApiProblems}. Se registra en el log con su causa; la respuesta no dice nada de ella.
 */
@Slf4j
@RestControllerAdvice(annotations = RestController.class)
public class ExchangeRateRestExceptionHandler {

    private static final String UNAVAILABLE_TITLE = "problem.unavailable.title";

    private final ApiProblems problems;

    /**
     * Crea el manejador con los mensajes de error que usa para construir la respuesta.
     *
     * @param messages mensajes de error de la aplicación
     */
    public ExchangeRateRestExceptionHandler(ErrorMessages messages) {
        this.problems = new ApiProblems(messages);
    }

    @ExceptionHandler(ExchangeRateUnavailableException.class)
    ProblemDetail handleExchangeRateUnavailable(ExchangeRateUnavailableException exception) {
        log.warn("El proveedor de tipos de cambio no responde", exception);
        return problems.of(HttpStatus.SERVICE_UNAVAILABLE, UNAVAILABLE_TITLE, exception);
    }
}
