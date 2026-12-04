package com.dawnrock.ddd.adapter.in;

import java.time.Duration;
import java.util.Objects;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Cuándo avisan los eventos de seguridad ({@code app.security.alerts.*}, #232, ADR 0031): cuando un mismo tipo de
 * evento llega {@code threshold} veces dentro de {@code window}. El bot de Telegram tiene sus propias propiedades.
 *
 * @param threshold eventos de un tipo que hacen saltar el aviso (10 por defecto)
 * @param window    ventana en la que cuentan, y silencio tras un aviso (10 minutos por defecto)
 */
@ConfigurationProperties(prefix = "app.security.alerts")
public record SecurityAlertsProperties(Integer threshold, Duration window) {

    static final int DEFAULT_THRESHOLD = 10;
    static final Duration DEFAULT_WINDOW = Duration.ofMinutes(10);

    public SecurityAlertsProperties {
        threshold = Objects.requireNonNullElse(threshold, DEFAULT_THRESHOLD);
        window = Objects.requireNonNullElse(window, DEFAULT_WINDOW);
        if (threshold < 1 || window.isNegative() || window.isZero()) {
            throw new IllegalStateException("El umbral y la ventana de los avisos de seguridad deben ser positivos");
        }
    }
}
