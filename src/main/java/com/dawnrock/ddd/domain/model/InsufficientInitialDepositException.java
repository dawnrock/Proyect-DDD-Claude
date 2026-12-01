package com.dawnrock.ddd.domain.model;

public class InsufficientInitialDepositException extends DomainException {

    public InsufficientInitialDepositException(MonetaryAmount deposit, MonetaryAmount minimum) {
        super("error.initial-deposit.insufficient", "El depósito inicial de {0} no alcanza el mínimo exigido de {1}",
                deposit.toString(), minimum.toString());
    }
}
