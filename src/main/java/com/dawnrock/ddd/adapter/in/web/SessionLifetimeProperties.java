package com.dawnrock.ddd.adapter.in.web;

import java.time.Duration;
import java.util.Objects;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Vida máxima de la sesión web ({@code app.security.session.*}, #290, ADR 0008). El plazo de inactividad no está aquí:
 * es {@code server.servlet.session.timeout}, que aplica el servidor.
 *
 * @param maxLifetime tiempo desde que se crea la sesión hasta que caduca, aunque tenga actividad (8 horas por defecto)
 */
@ConfigurationProperties(prefix = "app.security.session")
public record SessionLifetimeProperties(Duration maxLifetime) {

    static final Duration DEFAULT_MAX_LIFETIME = Duration.ofHours(8);

    /** Pone la vida máxima por defecto si no se configura y valida que sea positiva. */
    public SessionLifetimeProperties {
        maxLifetime = Objects.requireNonNullElse(maxLifetime, DEFAULT_MAX_LIFETIME);
        if (maxLifetime.isNegative() || maxLifetime.isZero()) {
            throw new IllegalStateException("La vida máxima de la sesión web debe ser positiva");
        }
    }
}
