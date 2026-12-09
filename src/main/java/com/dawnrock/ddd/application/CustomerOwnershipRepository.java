package com.dawnrock.ddd.application;

import java.util.Optional;

import com.dawnrock.ddd.domain.model.TaxId;

/**
 * Puerto de salida de la relación entre clientes y usuarios: con qué usuario entra cada cliente. Un cliente tiene un
 * único usuario y un usuario es de un único cliente (R30). Vive en {@code application} y no en {@code domain.model},
 * como {@link AccountOwnershipRepository}, porque la identidad del usuario no llega al dominio (ADR 0008). Lo
 * implementa un adaptador de {@code adapter.out.persistence}. Contrato: {@code docs/contracts/customer-sign-up.md}.
 */
public interface CustomerOwnershipRepository {

    /**
     * Asigna el usuario al cliente. Asignar de nuevo el mismo par no cambia nada; asignar otro usuario al mismo
     * cliente sustituye al anterior (los casos de uso solo asignan un usuario a un cliente nuevo).
     *
     * @param customer documento del cliente
     * @param username usuario que entra como ese cliente
     * @throws IllegalArgumentException si el usuario ya es de otro cliente (R30)
     * @throws NullPointerException si el documento o el usuario son nulos
     */
    void assign(TaxId customer, String username);

    /**
     * Busca el usuario que entra como un cliente.
     *
     * @param customer documento del cliente
     * @return el usuario del cliente; vacío si no tiene ninguno
     * @throws NullPointerException si el documento es nulo
     */
    Optional<String> usernameOf(TaxId customer);

    /**
     * Busca el cliente al que pertenece un usuario.
     *
     * @param username usuario que entra
     * @return el documento del cliente; vacío si el usuario no es de ningún cliente
     * @throws NullPointerException si el usuario es nulo
     */
    Optional<TaxId> customerOf(String username);
}
