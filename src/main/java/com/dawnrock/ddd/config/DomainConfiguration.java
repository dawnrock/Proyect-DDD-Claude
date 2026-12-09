package com.dawnrock.ddd.config;

import java.time.Clock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.dawnrock.ddd.application.AccountOpeningService;
import com.dawnrock.ddd.application.AccountOwnershipRepository;
import com.dawnrock.ddd.application.AccountSegmentReviewService;
import com.dawnrock.ddd.application.CheckingAccountQueryService;
import com.dawnrock.ddd.application.CustomerOwnershipRepository;
import com.dawnrock.ddd.application.MoneyMovementService;
import com.dawnrock.ddd.application.UnitOfWork;
import com.dawnrock.ddd.application.listener.AuditLogListener;
import com.dawnrock.ddd.application.listener.CustomerNotificationListener;
import com.dawnrock.ddd.domain.model.AccountNumberSequence;
import com.dawnrock.ddd.domain.model.CheckingAccountFactory;
import com.dawnrock.ddd.domain.model.CheckingAccountRepository;
import com.dawnrock.ddd.domain.model.CustomerRepository;
import com.dawnrock.ddd.domain.model.DomainEventPublisher;
import com.dawnrock.ddd.domain.model.IncomeVerifier;
import com.dawnrock.ddd.domain.service.MoneyTransferService;
import com.dawnrock.ddd.domain.service.SegmentReviewService;

/**
 * Construye el núcleo del hexágono (#20), que no lleva anotaciones de Spring, y le entrega sus adaptadores. Los
 * adaptadores de salida siguen registrándose solos ({@code @Component}/{@code @Repository}, son package-private y viven
 * fuera del núcleo); aquí se reciben por el tipo de su puerto.
 */
@Configuration
public class DomainConfiguration {

    /**
     * Servicio de dominio de la transferencia de dinero entre dos cuentas.
     *
     * @return el servicio de transferencias
     */
    @Bean
    public MoneyTransferService moneyTransferService() {
        return new MoneyTransferService();
    }

    /**
     * Revisión del segmento: vuelve a consultar los ingresos por el mismo puerto que la factoría.
     *
     * @param incomeVerifier puerto de ingresos verificados, el mismo que usa la factoría
     * @return el servicio de revisión del segmento
     */
    @Bean
    public SegmentReviewService segmentReviewService(IncomeVerifier incomeVerifier) {
        return new SegmentReviewService(incomeVerifier);
    }

    /**
     * Reloj con el que la aplicación pregunta la hora; los tests lo sustituyen por uno que se puede adelantar.
     *
     * @return el reloj del sistema, en UTC
     */
    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }

    /**
     * Crea la factoría que abre las cuentas con su numeración y su verificación de ingresos.
     *
     * @param numbering      numeración que asigna el IBAN de cada cuenta nueva
     * @param incomeVerifier verificación de los ingresos del titular
     * @return la factoría de cuentas
     */
    @Bean
    public CheckingAccountFactory checkingAccountFactory(AccountNumberSequence numbering,
                                                         IncomeVerifier incomeVerifier) {
        return new CheckingAccountFactory(numbering, incomeVerifier);
    }

    /**
     * Implementa {@code CheckingAccountQueries}; los adaptadores de entrada reciben cada servicio por su puerto.
     *
     * @param repository        repositorio de cuentas corrientes
     * @param ownership         propietario de cada cuenta
     * @param unitOfWork        unidad de trabajo de cada caso de uso
     * @param customers         repositorio de clientes
     * @param customerOwnership usuario de cada cliente
     * @return el servicio de consultas de cuentas
     */
    @Bean
    public CheckingAccountQueryService checkingAccountQueryService(CheckingAccountRepository repository,
                                                                   AccountOwnershipRepository ownership,
                                                                   UnitOfWork unitOfWork, CustomerRepository customers,
                                                                   CustomerOwnershipRepository customerOwnership) {
        return new CheckingAccountQueryService(repository, ownership, unitOfWork, customers, customerOwnership);
    }

    /**
     * Implementa {@code AccountOpeningCommands}: apertura, alta de clientes, otra cuenta y regeneración del IBAN.
     *
     * @param repository        repositorio de cuentas corrientes
     * @param ownership         propietario de cada cuenta
     * @param publisher         publicador de los eventos de dominio
     * @param factory           factoría que abre las cuentas
     * @param unitOfWork        unidad de trabajo de cada caso de uso
     * @param customers         repositorio de clientes
     * @param customerOwnership usuario de cada cliente
     * @return el servicio de apertura de cuentas y altas de clientes
     */
    @Bean
    public AccountOpeningService accountOpeningService(CheckingAccountRepository repository,
                                                       AccountOwnershipRepository ownership,
                                                       DomainEventPublisher publisher, CheckingAccountFactory factory,
                                                       UnitOfWork unitOfWork, CustomerRepository customers,
                                                       CustomerOwnershipRepository customerOwnership) {
        return new AccountOpeningService(repository, ownership, publisher, factory, unitOfWork, customers,
                customerOwnership);
    }

    /**
     * Implementa {@code MoneyMovementCommands}: ingresos, retiradas y transferencias.
     *
     * @param repository      repositorio de cuentas corrientes
     * @param ownership       propietario de cada cuenta
     * @param publisher       publicador de los eventos de dominio
     * @param transferService servicio de dominio de las transferencias
     * @param segmentReview   servicio de revisión del segmento
     * @param clock           reloj que da la hora de cada operación
     * @param unitOfWork      unidad de trabajo de cada caso de uso
     * @return el servicio de movimientos de dinero
     */
    @Bean
    public MoneyMovementService moneyMovementService(CheckingAccountRepository repository,
                                                     AccountOwnershipRepository ownership,
                                                     DomainEventPublisher publisher,
                                                     MoneyTransferService transferService,
                                                     SegmentReviewService segmentReview, Clock clock,
                                                     UnitOfWork unitOfWork) {
        return new MoneyMovementService(repository, ownership, publisher, transferService, segmentReview, clock,
                unitOfWork);
    }

    /**
     * Implementa {@code SegmentReviewCommands}: la revisión periódica de segmentos que dispara la tarea programada.
     *
     * @param repository    repositorio de cuentas corrientes
     * @param publisher     publicador de los eventos de dominio
     * @param segmentReview servicio de revisión del segmento
     * @param clock         reloj que da la hora de cada revisión
     * @param unitOfWork    unidad de trabajo de cada caso de uso
     * @return el servicio de revisión periódica de segmentos
     */
    @Bean
    public AccountSegmentReviewService accountSegmentReviewService(CheckingAccountRepository repository,
                                                                   DomainEventPublisher publisher,
                                                                   SegmentReviewService segmentReview, Clock clock,
                                                                   UnitOfWork unitOfWork) {
        return new AccountSegmentReviewService(repository, publisher, segmentReview, clock, unitOfWork);
    }

    /**
     * Consumidores de los eventos de dominio: Spring les entrega cada evento por su {@code @EventListener}.
     *
     * @return el consumidor de auditoría, que registra cada evento
     */
    @Bean
    public AuditLogListener auditLogListener() {
        return new AuditLogListener();
    }

    /**
     * Consumidor que avisa al cliente de sus movimientos; el aviso es simulado y solo se escribe en el log.
     *
     * @return el consumidor de avisos al cliente
     */
    @Bean
    public CustomerNotificationListener customerNotificationListener() {
        return new CustomerNotificationListener();
    }
}
