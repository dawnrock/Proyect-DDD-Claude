package com.dawnrock.ddd.adapter.out.persistence;

import com.dawnrock.ddd.application.AccountOwnershipRepository;
import com.dawnrock.ddd.application.CustomerOwnershipRepository;
import com.dawnrock.ddd.application.UnitOfWork;
import com.dawnrock.ddd.domain.model.AccountNumberSequence;
import com.dawnrock.ddd.domain.model.CheckingAccountRepository;
import com.dawnrock.ddd.domain.model.CurrencyQuoteRepository;
import com.dawnrock.ddd.domain.model.CustomerRepository;
import com.dawnrock.ddd.domain.model.JournalEntryRepository;

/**
 * Adaptadores de persistencia en memoria para los tests de otros paquetes. Los adaptadores son package-private: fuera
 * de {@code adapter.out.persistence} solo se conocen por su puerto, y así los devuelve esta clase.
 */
public final class PersistenceTestAdapters {

    private PersistenceTestAdapters() {
    }

    /** Un repositorio de cuentas en memoria, vacío. */
    public static CheckingAccountRepository accounts() {
        return new InMemoryCheckingAccountRepository();
    }

    /** Una numeración de cuentas en memoria, que empieza desde el primer número. */
    public static AccountNumberSequence accountNumbers() {
        return new InMemoryAccountNumberSequence();
    }

    /** La unidad de trabajo en memoria (un cerrojo para todos los casos de uso, #78). */
    public static UnitOfWork unitOfWork() {
        return new InMemoryUnitOfWork();
    }

    /** Un repositorio de clientes en memoria, vacío. */
    public static CustomerRepository customers() {
        return new InMemoryCustomerRepository();
    }

    /** Un repositorio de usuarios de clientes en memoria, vacío. */
    public static CustomerOwnershipRepository customerOwnership() {
        return new InMemoryCustomerOwnershipRepository();
    }

    /** Un repositorio de propietarios de cuentas en memoria, vacío. */
    public static AccountOwnershipRepository ownership() {
        return new InMemoryAccountOwnershipRepository();
    }

    /** Un repositorio de cotizaciones de cambio en memoria, vacío. */
    public static CurrencyQuoteRepository quotes() {
        return new InMemoryCurrencyQuoteRepository();
    }

    /** Un repositorio de asientos del libro mayor en memoria, vacío. */
    public static JournalEntryRepository journal() {
        return new InMemoryJournalEntryRepository();
    }
}
