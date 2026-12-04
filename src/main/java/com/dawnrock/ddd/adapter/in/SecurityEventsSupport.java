package com.dawnrock.ddd.adapter.in;

import java.time.Clock;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.dawnrock.ddd.application.SecurityAlerts;

/**
 * Los eventos de seguridad y su aviso (#232, ADR 0031). La importa {@link SecuritySupport}, así que llega a la
 * aplicación y a todos los tests web que importan el soporte de seguridad.
 */
@Configuration
@EnableConfigurationProperties(SecurityAlertsProperties.class)
public class SecurityEventsSupport {

    /** El seudónimo del origen de los eventos, con una clave nueva en cada arranque. */
    @Bean
    public OriginPseudonym originPseudonym() {
        return new OriginPseudonym();
    }

    /**
     * Los eventos de seguridad. El aviso es un puerto de salida: sin su adaptador, como en los tests web, no se avisa a
     * nadie; sin el reloj del núcleo, el del sistema.
     */
    @Bean
    public SecurityEvents securityEvents(OriginPseudonym origins, SecurityAlertsProperties properties,
                                         ObjectProvider<SecurityAlerts> alerts, ObjectProvider<Clock> clock) {
        return new SecurityEvents(origins, properties, alerts.getIfAvailable(() -> (type, count, window) -> { }),
                clock.getIfAvailable(Clock::systemUTC));
    }

    /** El evento de las operaciones reservadas rechazadas, para los manejadores de errores de la API y de la web. */
    @Bean
    public ForbiddenOperationEvents forbiddenOperationEvents(SecurityEvents events, ClientIpResolver clientIps) {
        return new ForbiddenOperationEvents(events, clientIps);
    }

    /** La comprobación del límite de altas del paso 1 de la web, que registra los intentos rechazados. */
    @Bean
    public SignUpLimitCheck signUpLimitCheck(SignUpLimit limit, SecurityEvents events) {
        return new SignUpLimitCheck(limit, events);
    }
}
