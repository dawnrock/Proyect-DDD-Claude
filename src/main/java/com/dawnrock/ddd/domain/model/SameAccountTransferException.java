package com.dawnrock.ddd.domain.model;

public class SameAccountTransferException extends DomainException {

    public SameAccountTransferException(AccountNumber accountNumber) {
        super("error.transfer.same-account", "No se puede transferir a la misma cuenta: {0}", accountNumber.toString());
    }
}
