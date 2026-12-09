package com.dawnrock.ddd.config;

import java.time.Clock;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.dawnrock.ddd.application.AccountOwnershipRepository;
import com.dawnrock.ddd.application.ForeignCurrencyDepositService;
import com.dawnrock.ddd.application.UnitOfWork;
import com.dawnrock.ddd.domain.model.CheckingAccountRepository;
import com.dawnrock.ddd.domain.model.CurrencyQuoteFactory;
import com.dawnrock.ddd.domain.model.CurrencyQuoteRepository;
import com.dawnrock.ddd.domain.model.DomainEventPublisher;
import com.dawnrock.ddd.domain.model.ExchangeRateProvider;

/**
 * Construye el ingreso en otra divisa (#257), como {@link DomainConfiguration} el resto del núcleo: el dominio y la
 * aplicación no llevan anotaciones de Spring. El proveedor de tipos de cambio y el repositorio de cotizaciones se
 * reciben por el tipo de su puerto; el proveedor lo elige {@code app.exchange-rates.provider}.
 */
@Configuration
@EnableConfigurationProperties(QuotePolicyProperties.class)
public class ForeignCurrencyDepositConfiguration {

    /**
     * El tipo de mercado sale del proveedor elegido; el margen y la validez, de la política del banco.
     *
     * @param provider proveedor del tipo de mercado
     * @param policy   margen y validez de las cotizaciones
     * @return la factoría de cotizaciones
     */
    @Bean
    public CurrencyQuoteFactory currencyQuoteFactory(ExchangeRateProvider provider, QuotePolicyProperties policy) {
        return new CurrencyQuoteFactory(provider, policy.margin(), policy.quoteValidity());
    }

    /**
     * Implementa {@code ForeignCurrencyDepositCommands}: cotizar un ingreso en otra divisa y canjear la cotización.
     *
     * @param repository   repositorio de cuentas corrientes
     * @param ownership    propietario de cada cuenta
     * @param quotes       repositorio de cotizaciones
     * @param publisher    publicador de los eventos de dominio
     * @param factory      factoría de cotizaciones
     * @param clock        reloj que da la hora de cada operación
     * @param unitOfWork   unidad de trabajo de cada caso de uso
     * @return el servicio de ingresos en otra divisa
     */
    @Bean
    public ForeignCurrencyDepositService foreignCurrencyDepositService(CheckingAccountRepository repository,
                                                                       AccountOwnershipRepository ownership,
                                                                       CurrencyQuoteRepository quotes,
                                                                       DomainEventPublisher publisher,
                                                                       CurrencyQuoteFactory factory, Clock clock,
                                                                       UnitOfWork unitOfWork) {
        return new ForeignCurrencyDepositService(repository, ownership, quotes, publisher, factory, clock, unitOfWork);
    }
}
