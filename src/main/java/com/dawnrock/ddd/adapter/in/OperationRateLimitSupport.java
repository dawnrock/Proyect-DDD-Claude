package com.dawnrock.ddd.adapter.in;

import java.time.Clock;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * El límite por operación de dinero y su comprobación (#309, ADR 0037). Va aparte de {@link SecuritySupport} para no
 * recargar su acoplamiento; la importa {@link SecuritySupport}, así que llega a la aplicación y a los tests web que
 * importan el soporte de seguridad. Usa los eventos de seguridad de {@link SecurityEventsSupport}, que es su hermano.
 */
@Configuration
@EnableConfigurationProperties(OperationRateLimitProperties.class)
public class OperationRateLimitSupport {

    /**
     * Operaciones de dinero recientes por usuario, por IP y en total (#309, ADR 0037). Sin el reloj del núcleo, el del
     * sistema.
     *
     * @param properties los límites de operaciones recientes
     * @param clock      el proveedor del reloj del núcleo, si hay uno
     * @return el límite por operación de dinero
     */
    @Bean
    public OperationRateLimit operationRateLimit(OperationRateLimitProperties properties, ObjectProvider<Clock> clock) {
        return new OperationRateLimit(properties, clock.getIfAvailable(Clock::systemUTC));
    }

    /**
     * La comprobación del límite por operación de dinero, que registra los rechazos como evento de seguridad.
     *
     * @param limit  el límite por operación de dinero
     * @param events los eventos de seguridad donde se anotan los rechazos
     * @return la comprobación del límite por operación
     */
    @Bean
    public OperationRateLimitCheck operationRateLimitCheck(OperationRateLimit limit, SecurityEvents events) {
        return new OperationRateLimitCheck(limit, events);
    }
}
