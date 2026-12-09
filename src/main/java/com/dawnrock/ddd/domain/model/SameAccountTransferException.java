package com.dawnrock.ddd.domain.model;

/** Transferencia de una cuenta a sí misma (R17). */
public class SameAccountTransferException extends DomainException {

    /**
     * Crea el error con la cuenta que es a la vez origen y destino.
     *
     * @param accountNumber cuenta de origen y destino
     */
    public SameAccountTransferException(AccountNumber accountNumber) {
        super("error.transfer.same-account", "No se puede transferir a la misma cuenta: {0}", accountNumber.toString());
    }
}
