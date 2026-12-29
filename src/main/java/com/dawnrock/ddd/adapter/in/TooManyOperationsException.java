package com.dawnrock.ddd.adapter.in;

import java.time.Duration;
import java.util.List;

import com.dawnrock.ddd.domain.model.Translatable;

/**
 * Operación de dinero rechazada por el límite por operación, por usuario o por IP (#309, ADR 0037). {@link #retryAfter()}
 * es lo que falta para que haya sitio. El mensaje no dice qué límite se alcanzó.
 */
public class TooManyOperationsException extends RuntimeException implements Translatable {

    private final transient Duration retryAfter;

    /**
     * Crea la excepción con el tiempo que falta para que haya sitio.
     *
     * @param retryAfter tiempo que falta para que haya sitio en el límite
     */
    public TooManyOperationsException(Duration retryAfter) {
        super("Demasiadas operaciones en este momento: inténtalo de nuevo más tarde");
        this.retryAfter = retryAfter;
    }

    /**
     * Tiempo que falta para que haya sitio en el límite de operaciones.
     *
     * @return el tiempo de espera hasta la siguiente operación posible
     */
    public Duration retryAfter() {
        return retryAfter;
    }

    @Override
    public String messageCode() {
        return "error.operation.too-many";
    }

    @Override
    public List<Object> messageArguments() {
        return List.of();
    }
}
