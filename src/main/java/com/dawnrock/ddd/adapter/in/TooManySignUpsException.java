package com.dawnrock.ddd.adapter.in;

import java.time.Duration;
import java.util.List;

import com.dawnrock.ddd.domain.model.Translatable;

/**
 * Alta de cliente rechazada por el límite de altas por IP o en total (#131, ADR 0018). {@link #retryAfter()} es lo que
 * falta para que haya sitio. El mensaje no dice qué límite se alcanzó.
 */
public class TooManySignUpsException extends RuntimeException implements Translatable {

    private final transient Duration retryAfter;

    /**
     * Crea la excepción con el tiempo que falta para que haya sitio.
     *
     * @param retryAfter tiempo que falta para que haya sitio en el límite
     */
    public TooManySignUpsException(Duration retryAfter) {
        super("Demasiadas altas de clientes en este momento: inténtalo de nuevo más tarde");
        this.retryAfter = retryAfter;
    }

    /**
     * Tiempo que falta para que haya sitio en el límite de altas.
     *
     * @return el tiempo de espera hasta la siguiente alta posible
     */
    public Duration retryAfter() {
        return retryAfter;
    }

    @Override
    public String messageCode() {
        return "error.sign-up.too-many";
    }

    @Override
    public List<Object> messageArguments() {
        return List.of();
    }
}
