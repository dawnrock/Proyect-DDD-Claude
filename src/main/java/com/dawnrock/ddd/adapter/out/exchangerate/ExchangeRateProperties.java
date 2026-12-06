package com.dawnrock.ddd.adapter.out.exchangerate;

import java.net.URI;
import java.time.Duration;
import java.util.Objects;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * El proveedor real de tipos de cambio, Frankfurter (#257): {@code app.exchange-rates.base-url} y
 * {@code app.exchange-rates.timeout}. El resto de {@code app.exchange-rates.*} (el proveedor que se elige, el margen y la
 * validez de la cotización) lo lee {@code config}. No lleva secretos: la API es pública y no pide clave.
 *
 * @param baseUrl raíz de la API ({@code https://api.frankfurter.dev/v1} por defecto); http o https
 * @param timeout tiempo máximo de cada consulta, conexión incluida (5 s por defecto)
 */
@ConfigurationProperties(prefix = "app.exchange-rates")
record ExchangeRateProperties(URI baseUrl, Duration timeout) {

    static final URI DEFAULT_BASE_URL = URI.create("https://api.frankfurter.dev/v1");
    static final Duration DEFAULT_TIMEOUT = Duration.ofSeconds(5);

    ExchangeRateProperties {
        baseUrl = Objects.requireNonNullElse(baseUrl, DEFAULT_BASE_URL);
        timeout = Objects.requireNonNullElse(timeout, DEFAULT_TIMEOUT);
        if (!"http".equals(baseUrl.getScheme()) && !"https".equals(baseUrl.getScheme()) || baseUrl.getHost() == null) {
            throw new IllegalStateException(
                    "La dirección del proveedor de tipos de cambio debe ser una URL http o https absoluta");
        }
        if (timeout.isZero() || timeout.isNegative()) {
            throw new IllegalStateException("La espera máxima del proveedor de tipos de cambio debe ser positiva");
        }
    }
}
