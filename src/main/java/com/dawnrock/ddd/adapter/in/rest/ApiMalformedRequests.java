package com.dawnrock.ddd.adapter.in.rest;

import java.io.IOException;
import java.util.Locale;
import java.util.Optional;

import org.apache.tomcat.util.http.InvalidParameterException;
import org.springframework.http.HttpStatus;
import org.springframework.security.web.firewall.HttpStatusRequestRejectedHandler;
import org.springframework.security.web.firewall.RequestRejectedException;
import org.springframework.security.web.firewall.RequestRejectedHandler;
import org.springframework.web.servlet.LocaleResolver;

import com.dawnrock.ddd.adapter.in.ErrorMessages;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;

/**
 * El 400 de una petición a la API tan mal formada que no llega a un controlador (#282): una dirección o una cabecera que
 * rechaza el cortafuegos de Spring Security, que actúa antes de cualquier filtro, o un parámetro que Tomcat no puede
 * descodificar. Es un {@code ProblemDetail} con {@code request.malformed}, como el de un JSON mal formado. No se registra
 * como fallo: lo provoca quien envía la petición. En la web se conserva la respuesta de Spring Security, que acaba en la
 * página {@code error/4xx}.
 */
@RequiredArgsConstructor
final class ApiMalformedRequests implements RequestRejectedHandler {

    private static final String API = "/api/";

    private final ErrorMessages messages;
    private final LocaleResolver locales;
    private final RequestRejectedHandler web = new HttpStatusRequestRejectedHandler();

    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response, RequestRejectedException exception)
            throws IOException, ServletException {
        if (request.getRequestURI().startsWith(API) && !response.isCommitted()) {
            answer(request, response);
        } else {
            web.handle(request, response, exception);
        }
    }

    /** Escribe el 400 en el idioma de la petición. */
    void answer(HttpServletRequest request, HttpServletResponse response) throws IOException {
        response.resetBuffer();
        Locale locale = locales.resolveLocale(request);
        ApiErrorResponses.writeProblem(response, HttpStatus.BAD_REQUEST,
                messages.text(locale, RestExceptionHandler.BAD_REQUEST_TITLE),
                messages.text(locale, "problem.malformed.detail"), RestExceptionHandler.MALFORMED);
    }

    /**
     * Si al fallo ya le responde el servidor con su código: un rechazo del cortafuegos de Spring Security, que llega a
     * {@link #handle} si nadie lo captura, o un cuerpo de formulario demasiado grande, que Tomcat responde con un 413.
     */
    static boolean isAnsweredByTheServer(Throwable failure) {
        return find(failure, RequestRejectedException.class).isPresent()
                || find(failure, InvalidParameterException.class).filter(e -> !isBadRequest(e)).isPresent();
    }

    /** Si el fallo es un parámetro que Tomcat no ha podido descodificar. */
    static boolean isUndecodableParameter(Throwable failure) {
        return find(failure, InvalidParameterException.class).filter(ApiMalformedRequests::isBadRequest).isPresent();
    }

    private static boolean isBadRequest(InvalidParameterException exception) {
        return exception.getErrorCode() == HttpStatus.BAD_REQUEST.value();
    }

    /** La primera causa de ese tipo: Spring envuelve en una {@link ServletException} lo que falla en un controlador. */
    private static <T extends Throwable> Optional<T> find(Throwable failure, Class<T> type) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (type.isInstance(cause)) {
                return Optional.of(type.cast(cause));
            }
        }
        return Optional.empty();
    }
}
