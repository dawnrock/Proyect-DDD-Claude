package com.dawnrock.ddd.application;

import java.util.UUID;

/** No existe ninguna cuenta con el id pedido. La presentación lo traduce a 404. */
public class AccountNotFoundException extends NotFoundException {

    /**
     * Indica qué cuenta no existe; el mensaje lleva su id.
     *
     * @param id identificador de la cuenta pedida
     */
    public AccountNotFoundException(UUID id) {
        super("error.account.not-found", "No existe la cuenta {0}", id.toString());
    }
}
