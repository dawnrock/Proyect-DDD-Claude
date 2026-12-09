package com.dawnrock.ddd.adapter.in;

import java.time.Duration;
import java.util.List;

import org.springframework.security.core.AuthenticationException;

import com.dawnrock.ddd.domain.model.Translatable;

/**
 * Inicio de sesión rechazado por demasiados intentos fallidos (#130, ADR 0017). El mensaje es el mismo exista o no el
 * usuario, para no revelarlo; {@link #retryAfter()} es lo que le queda al bloqueo.
 */
public class TooManyLoginAttemptsException extends AuthenticationException implements Translatable {

    private final transient Duration retryAfter;

    /**
     * Crea la excepción con el tiempo que le queda al bloqueo.
     *
     * @param retryAfter tiempo que falta para poder volver a intentarlo
     */
    public TooManyLoginAttemptsException(Duration retryAfter) {
        super("Demasiados intentos fallidos de inicio de sesión");
        this.retryAfter = retryAfter;
    }

    /**
     * Tiempo que le queda al bloqueo.
     *
     * @return el tiempo de espera hasta el siguiente intento
     */
    public Duration retryAfter() {
        return retryAfter;
    }

    @Override
    public String messageCode() {
        return "error.login.too-many-attempts";
    }

    @Override
    public List<Object> messageArguments() {
        return List.of();
    }
}
