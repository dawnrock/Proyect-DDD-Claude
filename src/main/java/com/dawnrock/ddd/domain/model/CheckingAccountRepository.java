package com.dawnrock.ddd.domain.model;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Puerto de salida del agregado {@link CheckingAccount}: lo que el núcleo necesita para guardar y recuperar cuentas,
 * sin saber dónde se guardan. Lo implementa un adaptador de {@code adapter.out.persistence}. Un repositorio por
 * agregado: los movimientos se guardan dentro de la cuenta.
 *
 * <p>Contrato común a cualquier implementación: {@code CheckingAccountRepositoryContract} (tests).
 */
public interface CheckingAccountRepository {

    /**
     * Guarda la cuenta, o la sustituye si ya existe una con su id.
     *
     * @param account cuenta a guardar
     * @return la cuenta guardada
     *
     * @throws NullPointerException si la cuenta es nula
     * @throws IllegalStateException si otra cuenta ya usa su número de cuenta (equivale a un índice único en una base
     *     de datos)
     */
    CheckingAccount save(CheckingAccount account);

    /**
     * Busca una cuenta por su id.
     *
     * @param id identificador de la cuenta
     * @return la cuenta, o vacío si no existe
     * @throws NullPointerException si el id es nulo
     */
    Optional<CheckingAccount> findById(UUID id);

    /**
     * Busca una cuenta por su número de cuenta.
     *
     * @param accountNumber número de cuenta a buscar
     * @return la cuenta, o vacío si ninguna la tiene
     * @throws NullPointerException si el número de cuenta es nulo
     */
    Optional<CheckingAccount> findByAccountNumber(AccountNumber accountNumber);

    /**
     * Todas las cuentas, ordenadas por número de cuenta, en una lista que no se puede modificar.
     *
     * @return las cuentas, ordenadas por número de cuenta
     */
    List<CheckingAccount> findAll();
}
