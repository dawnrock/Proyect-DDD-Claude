package com.dawnrock.ddd.domain.model;

/** Ya hay un cliente con ese documento (R30): un cliente no se da de alta dos veces, aunque cambie el correo. */
public class DuplicateCustomerException extends DomainException {

    public DuplicateCustomerException(TaxId taxId) {
        super("error.customer.duplicate",
                "Ya eres cliente de monA Bank: ya hay un cliente con el documento {0}. Entra con tu usuario",
                taxId.toString());
    }
}
