package com.dawnrock.ddd.domain.model;

/** Depósito inicial insuficiente: la cuenta no se abre con menos del mínimo exigido (R1). */
public class InsufficientInitialDepositException extends DomainException {

    /**
     * Crea el error con el depósito recibido y el mínimo exigido.
     *
     * @param deposit depósito inicial que se quería ingresar
     * @param minimum depósito inicial mínimo exigido
     */
    public InsufficientInitialDepositException(MonetaryAmount deposit, MonetaryAmount minimum) {
        super("error.initial-deposit.insufficient", "El depósito inicial de {0} no alcanza el mínimo exigido de {1}",
                deposit.toString(), minimum.toString());
    }
}
