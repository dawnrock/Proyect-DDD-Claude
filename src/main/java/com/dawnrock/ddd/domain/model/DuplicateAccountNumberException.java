package com.dawnrock.ddd.domain.model;

public class DuplicateAccountNumberException extends DomainException {

    public DuplicateAccountNumberException(AccountNumber accountNumber) {
        super("error.account-number.duplicate", "Ya existe una cuenta con el número {0}", accountNumber.toString());
    }
}
