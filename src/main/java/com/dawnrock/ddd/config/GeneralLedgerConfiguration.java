package com.dawnrock.ddd.config;

import java.time.Clock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.dawnrock.ddd.application.FailedEventService;
import com.dawnrock.ddd.application.FailedEvents;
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
     *
     * @param journal    repositorio de asientos del libro mayor
     * @param accounts   repositorio de cuentas corrientes
     * @param unitOfWork unidad de trabajo de cada caso de uso
     * @param clock      reloj que da la hora de cada operación
     * @return el servicio del libro mayor
     */
    @Bean
    public GeneralLedgerService generalLedgerService(JournalEntryRepository journal, CheckingAccountRepository accounts,
                                                     UnitOfWork unitOfWork, Clock clock) {
        return new GeneralLedgerService(journal, accounts, unitOfWork, clock);
    }

    /**
     * Implementa {@code RevaluationCommands}: revaloriza la posición en divisa (#261).
     *
     * @param journal    repositorio de asientos del libro mayor
     * @param rates      proveedor de los tipos de cambio
     * @param unitOfWork unidad de trabajo de cada caso de uso
     * @param clock      reloj que da la hora de cada operación
     * @return el servicio de revalorización
     */
    @Bean
    public RevaluationService revaluationService(JournalEntryRepository journal, ExchangeRateProvider rates,
                                                 UnitOfWork unitOfWork, Clock clock) {
        return new RevaluationService(journal, rates, unitOfWork, clock);
    }

    /**
     * Implementa {@code FailedEventQueries} y {@code FailedEventCommands}: los eventos sin entregar (#298), los que el
     * libro mayor todavía no ha podido asentar.
     *
     * @param events     eventos sin entregar
     * @param unitOfWork unidad de trabajo de cada caso de uso
     * @return el servicio de los eventos sin entregar
     */
    @Bean
    public FailedEventService failedEventService(FailedEvents events, UnitOfWork unitOfWork) {
        return new FailedEventService(events, unitOfWork);
    }

    /**
     * Consumidor de los eventos de dominio que se asientan: Spring le entrega cada evento por su {@code @EventListener}.
     *
     * @param ledger servicio del libro mayor que asienta los eventos
     * @return el consumidor que asienta los eventos en el libro mayor
     */
    @Bean
    public GeneralLedgerListener generalLedgerListener(GeneralLedgerService ledger) {
        return new GeneralLedgerListener(ledger);
    }
}
