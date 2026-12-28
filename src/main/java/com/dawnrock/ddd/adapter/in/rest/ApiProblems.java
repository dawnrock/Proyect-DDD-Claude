package com.dawnrock.ddd.adapter.in.rest;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.validation.BindingResult;

import com.dawnrock.ddd.adapter.in.ErrorMessages;
import com.dawnrock.ddd.domain.model.Translatable;

/**
 * Los {@link ProblemDetail} de la API en el idioma de la petición (#224, ADR 0029): título y detalle traducidos con
 * {@link ErrorMessages} y la propiedad {@code code}, estable para los clientes. La comparten
 * {@link RestExceptionHandler} y la cadena de seguridad ({@link ApiSecurityConfig}).
 */
final class ApiProblems {

    /** Propiedad del {@link ProblemDetail} con el código del error. */
    static final String CODE = "code";
    /** Código de un argumento rechazado que no es traducible (un error de programación que llega como 400). */
    static final String INVALID_ARGUMENT = "request.invalid-argument";

    private final ErrorMessages messages;

    ApiProblems(ErrorMessages messages) {
        this.messages = messages;
    }

    /** Un error traducido: su texto y su código si es traducible; si no, su mensaje y {@link #INVALID_ARGUMENT}. */
    ProblemDetail of(HttpStatus status, String titleKey, Throwable error) {
        String code = error instanceof Translatable translatable ? translatable.messageCode() : INVALID_ARGUMENT;
        return problem(status, titleKey, messages.of(error), code);
    }

    /** Un error con un detalle fijo de la API, por su clave y con sus datos. */
    ProblemDetail fixed(HttpStatus status, String titleKey, String detailKey, String code, Object... arguments) {
        return problem(status, titleKey, messages.text(detailKey, arguments), code);
    }

    /** Un fallo imprevisto (#282): los mismos textos y código que {@link ApiUnexpectedErrorFilter}. */
    ProblemDetail unexpected() {
        return fixed(HttpStatus.INTERNAL_SERVER_ERROR, ApiUnexpectedErrorFilter.UNEXPECTED_TITLE,
                ApiUnexpectedErrorFilter.UNEXPECTED_DETAIL, ApiUnexpectedErrorFilter.UNEXPECTED);
    }

    /** Un cuerpo que no pasa Bean Validation: los mensajes de cada campo ya llegan en el idioma de la petición. */
    ProblemDetail invalidFields(BindingResult result) {
        Map<String, String> errors = new LinkedHashMap<>();
        result.getFieldErrors().forEach(error -> errors.putIfAbsent(error.getField(), error.getDefaultMessage()));
        ProblemDetail problem = fixed(HttpStatus.BAD_REQUEST, RestExceptionHandler.BAD_REQUEST_TITLE,
                "problem.invalid-fields.detail", "request.invalid-fields", errors.size());
        problem.setProperty("errors", errors);
        return problem;
    }

    /** Traduce el título de un {@link ProblemDetail} que ha hecho Spring y le pone {@code code} si no lo tiene. */
    void complete(ProblemDetail problem, String titleKey, String code) {
        problem.setTitle(messages.text(titleKey));
        Map<String, Object> properties = problem.getProperties();
        if (properties == null || !properties.containsKey(CODE)) {
            problem.setProperty(CODE, code);
        }
    }

    private ProblemDetail problem(HttpStatus status, String titleKey, String detail, String code) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setTitle(messages.text(titleKey));
        problem.setProperty(CODE, code);
        return problem;
    }
}
