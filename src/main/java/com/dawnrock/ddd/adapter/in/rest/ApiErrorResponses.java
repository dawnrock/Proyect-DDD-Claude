package com.dawnrock.ddd.adapter.in.rest;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.web.servlet.LocaleResolver;

import com.dawnrock.ddd.adapter.in.AuthProperties;
import com.dawnrock.ddd.adapter.in.ClientIpResolver;
import com.dawnrock.ddd.adapter.in.ErrorMessages;
import com.dawnrock.ddd.adapter.in.SecurityEvent;
import com.dawnrock.ddd.adapter.in.SecurityEvents;
import com.dawnrock.ddd.application.ForbiddenOperationException;

import tools.jackson.databind.json.JsonMapper;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Los 401, 403 y 503 de la cadena de seguridad de la API ({@link ApiSecurityConfig}), como {@code ProblemDetail}
 * (RFC 9457) igual que {@link RestExceptionHandler}: en el idioma de la petición y con su {@code code} (#224,
 * ADR 0029). Se escriben antes del {@code DispatcherServlet}, así que el idioma lo da el {@link LocaleResolver}.
 *
 * <p>Sin token, el 401 dice dónde pedirlo: a la propia API con la autenticación local y a Auth0 sin ella (#199). Una
 * identidad de Auth0 sin vincular recibe un aviso que explica cómo vincularla; si no se pueden leer las claves de
 * Auth0, 503 ({@link Auth0UnavailableException}).
 *
 * <p>Un token no válido o de una identidad sin vincular deja el evento de seguridad {@code API_TOKEN_REJECTED}, y una
 * operación sin el rol, {@code API_ACCESS_DENIED} (#232, ADR 0031). Sin token no: cualquier rastreador lo provoca. Lo
 * importa {@link ApiSecurityConfig} como bean.
 */
final class ApiErrorResponses implements AuthenticationEntryPoint, AccessDeniedHandler {

    private static final String UNAVAILABLE_TITLE = "problem.unavailable.title";
    private static final String MISSING_TOKEN_DETAIL = "problem.missing-token.detail";
    /** El mismo aviso sin autenticación local (#199): el único token posible es el de acceso de Auth0. */
    private static final String MISSING_AUTH0_TOKEN_DETAIL = "problem.missing-auth0-token.detail";
    private static final String INVALID_TOKEN_DETAIL = "problem.invalid-token.detail";
    private static final String UNLINKED_DETAIL = "problem.unlinked-identity.detail";
    private static final String UNAVAILABLE_DETAIL = "problem.unavailable.detail";
    /** Serializa los errores de la cadena: solo textos y un número, no necesita la configuración de la aplicación. */
    private static final JsonMapper PROBLEM_JSON = JsonMapper.builder().build();

    private final ErrorMessages messages;
    private final LocaleResolver locales;
    private final String missingTokenDetail;
    private final SecurityEvents events;
    private final ClientIpResolver clientIps;

    ApiErrorResponses(ErrorMessages messages, LocaleResolver locales, AuthProperties auth, SecurityEvents events,
                      ClientIpResolver clientIps) {
        this.messages = messages;
        this.locales = locales;
        this.missingTokenDetail = auth.local() ? MISSING_TOKEN_DETAIL : MISSING_AUTH0_TOKEN_DETAIL;
        this.events = events;
        this.clientIps = clientIps;
    }

    /** Sin autenticar: sin token, con uno no válido o de una identidad sin vincular (401), o Auth0 caído (503). */
    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response, AuthenticationException exception)
            throws IOException {
        Locale locale = locales.resolveLocale(request);
        String title = messages.text(locale, RestExceptionHandler.UNAUTHENTICATED_TITLE);
        if (exception instanceof Auth0UnavailableException) {
            writeProblem(response, HttpStatus.SERVICE_UNAVAILABLE, messages.text(locale, UNAVAILABLE_TITLE),
                    messages.text(locale, UNAVAILABLE_DETAIL), "auth.unavailable");
        } else if (exception instanceof OAuth2AuthenticationException) {
            response.setHeader(HttpHeaders.WWW_AUTHENTICATE,
                    "Bearer error=\"invalid_token\", error_description=\"The token is invalid or expired\"");
            boolean unlinked = exception instanceof UnlinkedAccessTokenException;
            writeProblem(response, HttpStatus.UNAUTHORIZED, title,
                    messages.text(locale, unlinked ? UNLINKED_DETAIL : INVALID_TOKEN_DETAIL),
                    unlinked ? "auth.unlinked-identity" : "auth.invalid-token");
            events.record(SecurityEvent.API_TOKEN_REJECTED, clientIps.resolve(request),
                    unlinked ? "unlinked-identity" : "invalid-token");
        } else {
            response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
            writeProblem(response, HttpStatus.UNAUTHORIZED, title, messages.text(locale, missingTokenDetail),
                    "auth.unauthenticated");
        }
    }

    /** Sin el rol de administrador: 403 con la operación reservada que se intentaba y su código (libro mayor, #259). */
    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response, AccessDeniedException exception)
            throws IOException {
        Locale locale = locales.resolveLocale(request);
        ForbiddenOperationException operation = reservedOperation(request.getRequestURI());
        writeProblem(response, HttpStatus.FORBIDDEN, messages.text(locale, RestExceptionHandler.FORBIDDEN_TITLE),
                messages.of(operation, locale), operation.messageCode());
        events.record(SecurityEvent.API_ACCESS_DENIED, clientIps.resolve(request), operation.messageCode());
    }

    /**
     * El filtro que responde a los fallos imprevistos (#282), con los mismos textos e idioma. No es un bean: Spring Boot
     * registraría cualquier bean {@code Filter} para todas las peticiones, también las de la web.
     */
    ApiUnexpectedErrorFilter unexpectedErrors() {
        return new ApiUnexpectedErrorFilter(messages, locales);
    }

    /** Quien responde a lo que rechaza el cortafuegos de Spring Security (#282), con los mismos textos e idioma. */
    ApiMalformedRequests malformedRequests() {
        return new ApiMalformedRequests(messages, locales);
    }

    /** La operación reservada al administrador que se intentaba, según la ruta. */
    private static ForbiddenOperationException reservedOperation(String path) {
        if (path.startsWith("/api/bank/")) {
            return ForbiddenOperationException.viewGeneralLedger();
        }
        return path.endsWith("/account-number")
                ? ForbiddenOperationException.regenerateAccountNumber() : ForbiddenOperationException.openAccounts();
    }

    /**
     * Escribe el {@code ProblemDetail} (RFC 9457) de un error de la propia cadena, que ocurre fuera de Spring MVC y no
     * pasa por sus conversores. Se serializa con Jackson, no se monta con texto (#205): cualquier título o detalle da un
     * JSON válido. Campos y orden: {@code type}, {@code title}, {@code status}, {@code detail} y {@code code}.
     */
    static void writeProblem(HttpServletResponse response, HttpStatus status, String title, String detail, String code)
            throws IOException {
        Map<String, Object> problem = new LinkedHashMap<>();
        problem.put("type", "about:blank");
        problem.put("title", title);
        problem.put("status", status.value());
        problem.put("detail", detail);
        problem.put(ApiProblems.CODE, code);
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getOutputStream().write(PROBLEM_JSON.writeValueAsBytes(problem));
    }
}
