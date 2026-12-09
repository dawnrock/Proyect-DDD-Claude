package com.dawnrock.ddd.domain.model;

/** Ya existe otra cuenta con ese número (R16): no se abre una cuenta con un número en uso. */
public class DuplicateAccountNumberException extends DomainException {

    /**
     * Crea el error con el número de cuenta que ya usa otra cuenta.
     *
     * @param accountNumber número de cuenta repetido
     */
    public DuplicateAccountNumberException(AccountNumber accountNumber) {
        super("error.account-number.duplicate", "Ya existe una cuenta con el número {0}", accountNumber.toString());
    }
}
