package com.dawnrock.ddd.adapter.in.rest;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import com.dawnrock.ddd.adapter.in.Durations;
import com.dawnrock.ddd.adapter.in.ErrorMessages;
import com.dawnrock.ddd.adapter.in.TooManyOperationsException;

/**
 * Traduce a HTTP el límite por operación de dinero, por usuario, por IP o en total (#309, ADR 0037): 429 con
 * {@code Retry-After} en segundos y el título {@code Demasiadas operaciones}. El mensaje no dice qué límite se alcanzó.
 * Va en su propio {@code @RestControllerAdvice} para que {@link RestExceptionHandler} no crezca más (acoplamiento de
 * PMD), igual que {@link ExchangeRateRestExceptionHandler}, y comparte con él el formato {@link ProblemDetail} de
 * {@link ApiProblems}.
 */
@RestControllerAdvice(annotations = RestController.class)
public class OperationRateLimitRestExceptionHandler {

    private static final String TOO_MANY_OPERATIONS_TITLE = "problem.too-many-operations.title";

    private final ApiProblems problems;

    /**
     * Crea el manejador con los mensajes de error que usa para construir la respuesta.
     *
     * @param messages mensajes de error de la aplicación
     */
    public OperationRateLimitRestExceptionHandler(ErrorMessages messages) {
        this.problems = new ApiProblems(messages);
    }

    /**
     * Responde 429 con {@code Retry-After} en segundos enteros, redondeado hacia arriba y nunca menos de uno.
     *
     * @param exception el límite por operación alcanzado, con el tiempo de espera
     * @return la respuesta 429 con el {@link ProblemDetail} y la cabecera {@code Retry-After}
     */
    @ExceptionHandler(TooManyOperationsException.class)
    ResponseEntity<ProblemDetail> handleTooManyOperations(TooManyOperationsException exception) {
        long seconds = Durations.secondsRoundedUp(exception.retryAfter());
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                .header(HttpHeaders.RETRY_AFTER, String.valueOf(seconds))
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(problems.of(HttpStatus.TOO_MANY_REQUESTS, TOO_MANY_OPERATIONS_TITLE, exception));
    }
}
