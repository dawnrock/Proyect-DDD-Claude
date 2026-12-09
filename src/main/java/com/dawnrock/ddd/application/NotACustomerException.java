package com.dawnrock.ddd.application;

/** Quien pide abrir otra cuenta no es un cliente registrado (un administrador o un usuario sin alta de cliente). */
public class NotACustomerException extends OperationNotAllowedException {

    /**
     * Construye el error para el usuario que quiso abrir otra cuenta sin ser cliente.
     *
     * @param username usuario que hizo la petición
     */
    public NotACustomerException(String username) {
        super("error.not-a-customer", "El usuario {0} no es cliente de monA Bank: no puede abrir otra cuenta",
                username);
    }
}
