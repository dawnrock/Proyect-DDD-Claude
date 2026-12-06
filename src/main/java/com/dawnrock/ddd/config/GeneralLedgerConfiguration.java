package com.dawnrock.ddd.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.dawnrock.ddd.application.GeneralLedgerService;

/** Construye el libro mayor (#259): el dominio y la aplicación no llevan anotaciones de Spring. */
@Configuration
public class GeneralLedgerConfiguration {

    /** Implementa {@code GeneralLedgerQueries}: el resumen del libro mayor, solo para el administrador. */
    @Bean
    public GeneralLedgerService generalLedgerService() {
        return new GeneralLedgerService();
    }
}
