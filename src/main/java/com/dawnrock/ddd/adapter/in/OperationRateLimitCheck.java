package com.dawnrock.ddd.adapter.in;

/**
 * La comprobación del límite por operación de dinero que hacen los adaptadores de entrada (#309, ADR 0037): cuenta la
 * operación y, si algún límite (usuario, IP o total) está lleno, registra el rechazo como evento de seguridad (que
 * alimenta las alertas, ADR 0031) y lanza {@link TooManyOperationsException}. Lo crea {@link OperationRateLimitSupport}.
 */
public class OperationRateLimitCheck {

    private final OperationRateLimit limit;
    private final SecurityEvents events;

    /**
     * Crea la comprobación sobre el límite por operación y el registro de eventos de seguridad.
     *
     * @param limit  el límite por operación que cuenta y decide
     * @param events el registro donde se anotan los rechazos
     */
    public OperationRateLimitCheck(OperationRateLimit limit, SecurityEvents events) {
        this.limit = limit;
        this.events = events;
    }

    /**
     * Cuenta una operación de ese usuario desde esa IP: si algún límite está lleno, registra el rechazo y lanza la
     * excepción con el tiempo que falta; si no, no hace nada más.
     *
     * @param clientIp la IP de quien hace la operación
     * @param username el usuario que hace la operación
     * @throws TooManyOperationsException si algún límite (usuario, IP o total) está lleno
     */
    public void check(String clientIp, String username) {
        limit.register(clientIp, username).ifPresent(retryAfter -> {
            events.record(SecurityEvent.OPERATION_RATE_LIMITED, clientIp, "rate-limited");
            throw new TooManyOperationsException(retryAfter);
        });
    }
}
