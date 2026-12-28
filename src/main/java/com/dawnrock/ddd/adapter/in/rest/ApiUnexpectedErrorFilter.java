package com.dawnrock.ddd.adapter.in.rest;

import java.io.IOException;
import java.util.Locale;

import org.springframework.http.HttpStatus;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.LocaleResolver;

import com.dawnrock.ddd.adapter.in.ErrorMessages;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;

/**
 * El 500 de la API cuando algo falla de forma imprevista (#282, OWASP A10:2025): {@code ProblemDetail} (RFC 9457) en el
 * idioma de la petición y con el código {@link #UNEXPECTED}, sin nada de la excepción, que queda entera en el log.
 *
 * <p>Es un filtro y no un {@code @ExceptionHandler(Exception.class)} porque también ve lo que falla antes de llegar a
 * un controlador (por ejemplo, la base de datos al buscar el usuario de un token) y no compite con
 * {@link ExchangeRateRestExceptionHandler} ni con {@link RestExceptionHandler}: los errores que ellos traducen nunca
 * llegan aquí como excepción. Va el primero de la cadena de {@link ApiSecurityConfig}.
 */
@Slf4j
final class ApiUnexpectedErrorFilter extends OncePerRequestFilter {

    /** Código estable de un fallo imprevisto. */
    static final String UNEXPECTED = "server.unexpected";
    static final String UNEXPECTED_TITLE = "problem.unexpected.title";
    static final String UNEXPECTED_DETAIL = "problem.unexpected.detail";

    private final ErrorMessages messages;
    private final LocaleResolver locales;
    private final ApiMalformedRequests malformed;

    ApiUnexpectedErrorFilter(ErrorMessages messages, LocaleResolver locales) {
        super();
        this.messages = messages;
        this.locales = locales;
        this.malformed = new ApiMalformedRequests(messages, locales);
    }

    /**
     * Deja pasar la petición y, si falla, responde con el 500. Con la respuesta ya enviada no se puede reescribir: la
     * excepción sigue. Un {@link IOException} tampoco se trata: es el cliente, que ha cortado la conexión. Una petición mal
     * formada no es un fallo nuestro: la responde {@link ApiMalformedRequests} con un 400.
     */
    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        try {
            chain.doFilter(request, response);
        } catch (ServletException | RuntimeException e) {
            if (response.isCommitted() || ApiMalformedRequests.isRejectedByTheFirewall(e)) {
                throw e;
            }
            if (ApiMalformedRequests.isUndecodableParameter(e)) {
                malformed.answer(request, response);
                return;
            }
            log.error("Fallo imprevisto en la API", e);
            // Solo el cuerpo: reset() quitaría también las cabeceras de seguridad
            response.resetBuffer();
            Locale locale = locales.resolveLocale(request);
            ApiErrorResponses.writeProblem(response, HttpStatus.INTERNAL_SERVER_ERROR,
                    messages.text(locale, UNEXPECTED_TITLE), messages.text(locale, UNEXPECTED_DETAIL), UNEXPECTED);
        }
    }
}
