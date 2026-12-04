package com.dawnrock.ddd.adapter.in;

import java.time.Duration;
import java.util.Optional;

/**
 * La comprobación del límite de altas que hace la web en el paso 1, sin reservar nada (#131, ADR 0018): mirar el
 * formulario solo consulta, y enviarlo es un intento que, si el límite está lleno, se registra como alta rechazada
 * (#232, ADR 0031). Lo crea {@link SecurityEventsSupport}.
 */
public class SignUpLimitCheck {

    private final SignUpLimit limit;
    private final SecurityEvents events;

    public SignUpLimitCheck(SignUpLimit limit, SecurityEvents events) {
        this.limit = limit;
        this.events = events;
    }

    /** Lo que le falta a esa IP para poder darse de alta; vacío si puede. Solo consulta. */
    public Optional<Duration> lockedFor(String clientIp) {
        return limit.lockedFor(clientIp);
    }

    /** Como {@link #lockedFor}, pero para un intento de alta: si el límite está lleno, registra el rechazo. */
    public Optional<Duration> rejectIfLocked(String clientIp) {
        Optional<Duration> locked = limit.lockedFor(clientIp);
        locked.ifPresent(ignored -> CustomerRegistration.recordRejection(events, clientIp));
        return locked;
    }
}
