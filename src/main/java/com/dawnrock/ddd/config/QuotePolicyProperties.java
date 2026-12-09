package com.dawnrock.ddd.config;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.Objects;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * La política del banco para cotizar un cambio de divisa (#257): se lee de {@code app.exchange-rates.*} y se entrega a
 * {@code CurrencyQuoteFactory}, porque el dominio no lee propiedades. Las demás propiedades de ese prefijo (el proveedor
 * y su conexión) las lee el adaptador de salida.
 *
 * @param margin        fracción que el banco descuenta al tipo de mercado ({@code 0.005} es un 0,5 %, el valor por defecto)
 * @param quoteValidity cuánto dura una cotización (30 s por defecto)
 */
@ConfigurationProperties(prefix = "app.exchange-rates")
public record QuotePolicyProperties(BigDecimal margin, Duration quoteValidity) {

    static final BigDecimal DEFAULT_MARGIN = new BigDecimal("0.005");
    static final Duration DEFAULT_VALIDITY = Duration.ofSeconds(30);

    /**
     * Pone los valores por defecto a los componentes que no se indican.
     *
     * @param margin        margen del banco; si es nulo, 0,005 (0,5 %)
     * @param quoteValidity validez de la cotización; si es nula, 30 segundos
     */
    public QuotePolicyProperties {
        margin = Objects.requireNonNullElse(margin, DEFAULT_MARGIN);
        quoteValidity = Objects.requireNonNullElse(quoteValidity, DEFAULT_VALIDITY);
    }
}
