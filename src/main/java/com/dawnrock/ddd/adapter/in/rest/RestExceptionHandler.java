package com.dawnrock.ddd.adapter.in.rest;

import java.time.Duration;

import lombok.extern.slf4j.Slf4j;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.InternalAuthenticationServiceException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import com.dawnrock.ddd.adapter.in.Durations;
import com.dawnrock.ddd.adapter.in.ErrorMessages;
import com.dawnrock.ddd.adapter.in.ForbiddenOperationEvents;
import com.dawnrock.ddd.adapter.in.TooManyLoginAttemptsException;
import com.dawnrock.ddd.adapter.in.TooManySignUpsException;
import com.dawnrock.ddd.adapter.in.UsernameTakenException;
import com.dawnrock.ddd.application.NotFoundException;
import com.dawnrock.ddd.application.OperationNotAllowedException;
import com.dawnrock.ddd.domain.model.DomainException;

/**
 * Único punto de traducción de errores a HTTP para la API REST, con el formato {@link ProblemDetail}
 * (RFC 9457). Ver "Traducción de errores" en {@code docs/arquitectura/fase-1-capas.md}:
 * reglas de negocio → 422, recurso inexistente → 404, argumentos inválidos y validación → 400.
 *
 * <p>Título y detalle salen en el idioma de la petición con {@link ErrorMessages} (#224, ADR 0029), y cada error lleva
 * la propiedad {@code code}: la del error si es traducible y, si no, una fija del propio manejador ({@code request.*},
 * {@code media-type.*}, {@code auth.*}). Es estable: los clientes deciden con ella, no con el texto.
 */
@Slf4j
@RestControllerAdvice(annotations = RestController.class)
public class RestExceptionHandler extends ResponseEntityExceptionHandler {

    static final String BUSINESS_RULE_TITLE = "problem.business-rule.title";
    static final String NOT_FOUND_TITLE = "problem.not-found.title";
    static final String BAD_REQUEST_TITLE = "problem.bad-request.title";
    static final String FORBIDDEN_TITLE = "problem.forbidden.title";
    static final String UNAUTHENTICATED_TITLE = "problem.unauthenticated.title";
    static final String UNSUPPORTED_MEDIA_TYPE_TITLE = "problem.unsupported-media-type.title";
    static final String TOO_MANY_ATTEMPTS_TITLE = "problem.too-many-attempts.title";
    static final String TOO_MANY_SIGN_UPS_TITLE = "problem.too-many-sign-ups.title";
    /** Código de una petición mal formada: la que no entiende Spring y la que no llega a un controlador. */
    static final String MALFORMED = "request.malformed";
    private static final String MEDIA_TYPE_UNSUPPORTED = "media-type.unsupported";

    private final ApiProblems problems;
    private final ForbiddenOperationEvents forbiddenEvents;

    /**
     * Recibe los mensajes de error y el registro de operaciones prohibidas.
     *
     * @param messages        mensajes de error en el idioma de la petición
     * @param forbiddenEvents registro de los eventos de operaciones prohibidas
     */
    public RestExceptionHandler(ErrorMessages messages, ForbiddenOperationEvents forbiddenEvents) {
        this.problems = new ApiProblems(messages);
        this.forbiddenEvents = forbiddenEvents;
    }

    @ExceptionHandler(DomainException.class)
    ProblemDetail handleBusinessRule(DomainException exception) {
        return problems.of(HttpStatus.UNPROCESSABLE_CONTENT, BUSINESS_RULE_TITLE, exception);
    }

    /**
     * El usuario elegido en el alta ya existe. No es un {@code DomainException} (la identidad no llega al dominio),
     * pero para quien llama es una regla de negocio incumplida: 422.
     */
    @ExceptionHandler(UsernameTakenException.class)
    ProblemDetail handleUsernameTaken(UsernameTakenException exception) {
        return problems.of(HttpStatus.UNPROCESSABLE_CONTENT, BUSINESS_RULE_TITLE, exception);
    }

    /**
     * Operación reservada a administradores (red de seguridad tras la regla de URL de {@link ApiSecurityConfig}), o de
     * quien no es cliente. La reservada deja el evento de seguridad {@code OPERATION_FORBIDDEN} (#232).
     */
    @ExceptionHandler(OperationNotAllowedException.class)
    ProblemDetail handleNotAllowed(OperationNotAllowedException exception, WebRequest request) {
        forbiddenEvents.recordIfForbidden(exception, request);
        return problems.of(HttpStatus.FORBIDDEN, FORBIDDEN_TITLE, exception);
    }

    /**
     * Demasiados intentos fallidos al pedir un token (#130, ADR 0017): 429 con {@code Retry-After} en segundos. El mismo
     * mensaje exista o no el usuario.
     */
    @ExceptionHandler(TooManyLoginAttemptsException.class)
    ResponseEntity<ProblemDetail> handleTooManyAttempts(TooManyLoginAttemptsException exception) {
        return tooManyRequests(exception.retryAfter(), problems.fixed(HttpStatus.TOO_MANY_REQUESTS,
                TOO_MANY_ATTEMPTS_TITLE, "problem.too-many-attempts.detail", exception.messageCode()));
    }

    /**
     * Límite de altas de clientes por IP o en total (#131, ADR 0018): 429 con {@code Retry-After} en segundos. El mensaje
     * no dice qué límite se alcanzó.
     */
    @ExceptionHandler(TooManySignUpsException.class)
    ResponseEntity<ProblemDetail> handleTooManySignUps(TooManySignUpsException exception) {
        return tooManyRequests(exception.retryAfter(),
                problems.of(HttpStatus.TOO_MANY_REQUESTS, TOO_MANY_SIGN_UPS_TITLE, exception));
    }

    /** 429 con {@code Retry-After} en segundos enteros, redondeado hacia arriba y nunca menos de uno. */
    private static ResponseEntity<ProblemDetail> tooManyRequests(Duration retryAfter, ProblemDetail problem) {
        long seconds = Durations.secondsRoundedUp(retryAfter);
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                .header(HttpHeaders.RETRY_AFTER, String.valueOf(seconds))
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(problem);
    }

    /**
     * Credenciales erróneas al pedir un token ({@link TokenController}): 401 sin decir si falla el usuario o la contraseña.
     * Si lo que falla es la búsqueda del usuario (por ejemplo, la base de datos), es un fallo nuestro: se registra y se
     * responde con el 500 (#282).
     */
    @ExceptionHandler(AuthenticationException.class)
    ResponseEntity<ProblemDetail> handleAuthenticationFailure(AuthenticationException exception) {
        if (exception instanceof InternalAuthenticationServiceException) {
            log.error("Fallo imprevisto en la API", exception);
            return ResponseEntity.internalServerError().contentType(MediaType.APPLICATION_PROBLEM_JSON)
                    .body(problems.unexpected());
        }
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .header(HttpHeaders.WWW_AUTHENTICATE, "Bearer")
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(problems.fixed(HttpStatus.UNAUTHORIZED, UNAUTHENTICATED_TITLE, "error.login.bad-credentials",
                        "auth.bad-credentials"));
    }

    @ExceptionHandler(NotFoundException.class)
    ProblemDetail handleNotFound(NotFoundException exception) {
        return problems.of(HttpStatus.NOT_FOUND, NOT_FOUND_TITLE, exception);
    }

    /**
     * Argumentos que el dominio rechaza (importe no positivo, IBAN mal formado): no son reglas de negocio.
     * Es una red de seguridad: la presentación debería validarlos antes. Se registra en el log porque una
     * {@code IllegalArgumentException} también puede venir de un error de programación; si no es traducible, su
     * código es {@code request.invalid-argument}.
     */
    @ExceptionHandler(IllegalArgumentException.class)
    ProblemDetail handleInvalidArgument(IllegalArgumentException exception) {
        log.warn("Argumento no válido rechazado con 400", exception);
        return problems.of(HttpStatus.BAD_REQUEST, BAD_REQUEST_TITLE, exception);
    }

    /**
     * Los 400 que resuelve Spring (JSON mal formado, parámetros ausentes o de tipo incorrecto) usan el título del
     * contrato, traducido, y el código {@code request.malformed}; su detalle es el de Spring.
     * Los 500 que resuelve él mismo (una respuesta que no se puede escribir) no llegan a {@link ApiUnexpectedErrorFilter}:
     * se registran y se responden igual que allí (#282).
     */
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(Exception exception, Object body, HttpHeaders headers,
            HttpStatusCode status, WebRequest request) {
        ResponseEntity<Object> response = super.handleExceptionInternal(exception, body, headers, status, request);
        if (response != null && response.getBody() instanceof ProblemDetail problem
                && status.value() == HttpStatus.BAD_REQUEST.value()) {
            problems.complete(problem, BAD_REQUEST_TITLE, MALFORMED);
        }
        if (status.value() == HttpStatus.INTERNAL_SERVER_ERROR.value()) {
            log.error("Fallo imprevisto en la API", exception);
            return response == null ? null
                    : ResponseEntity.status(status).headers(response.getHeaders()).body(problems.unexpected());
        }
        return response;
    }

    /**
     * Un cuerpo que no es JSON (#110): 415 con el título y el detalle en el idioma de la petición, como el resto de
     * errores. Spring añade la cabecera {@code Accept} con los tipos admitidos; se conserva.
     */
    @Override
    protected ResponseEntity<Object> handleHttpMediaTypeNotSupported(HttpMediaTypeNotSupportedException exception,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        MediaType received = exception.getContentType();
        ProblemDetail problem = received == null
                ? problems.fixed(HttpStatus.UNSUPPORTED_MEDIA_TYPE, UNSUPPORTED_MEDIA_TYPE_TITLE,
                        "problem.media-type.missing.detail", MEDIA_TYPE_UNSUPPORTED)
                : problems.fixed(HttpStatus.UNSUPPORTED_MEDIA_TYPE, UNSUPPORTED_MEDIA_TYPE_TITLE,
                        "problem.media-type.unsupported.detail", MEDIA_TYPE_UNSUPPORTED,
                        received.getType() + "/" + received.getSubtype());
        return handleExceptionInternal(exception, problem, headers, status, request);
    }

    /**
     * Un cuerpo que no pasa Bean Validation: 400 con un mensaje por campo en {@code errors}. Los mensajes ya llegan en
     * el idioma de la petición: los resuelve el validador con los ficheros de mensajes (ADR 0029).
     */
    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException exception,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        return ResponseEntity.badRequest().body(problems.invalidFields(exception.getBindingResult()));
    }
}
