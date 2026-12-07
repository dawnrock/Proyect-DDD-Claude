package com.dawnrock.ddd.config;

import java.time.Clock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.dawnrock.ddd.application.GeneralLedgerService;
import com.dawnrock.ddd.application.RevaluationService;
import com.dawnrock.ddd.application.UnitOfWork;
import com.dawnrock.ddd.application.listener.GeneralLedgerListener;
import com.dawnrock.ddd.domain.model.CheckingAccountRepository;
import com.dawnrock.ddd.domain.model.ExchangeRateProvider;
import com.dawnrock.ddd.domain.model.JournalEntryRepository;

/** Construye el libro mayor (#259): el dominio y la aplicación no llevan anotaciones de Spring. */
@Configuration
public class GeneralLedgerConfiguration {

    /**
     * Implementa {@code GeneralLedgerQueries} y {@code GeneralLedgerCommands}: asienta los sucesos, da el resumen y
     * asienta y anula asientos manuales, solo para el administrador.
     */
    @Bean
    public GeneralLedgerService generalLedgerService(JournalEntryRepository journal, CheckingAccountRepository accounts,
                                                     UnitOfWork unitOfWork, Clock clock) {
        return new GeneralLedgerService(journal, accounts, unitOfWork, clock);
    }

    /** Implementa {@code RevaluationCommands}: revaloriza la posición en divisa (#261). */
    @Bean
    public RevaluationService revaluationService(JournalEntryRepository journal, ExchangeRateProvider rates,
                                                 UnitOfWork unitOfWork, Clock clock) {
        return new RevaluationService(journal, rates, unitOfWork, clock);
    }

    /** Consumidor de los eventos de dominio que se asientan: Spring le entrega cada evento por su {@code @EventListener}. */
    @Bean
    public GeneralLedgerListener generalLedgerListener(GeneralLedgerService ledger) {
        return new GeneralLedgerListener(ledger);
    }
}
