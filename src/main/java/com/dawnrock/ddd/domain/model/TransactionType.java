package com.dawnrock.ddd.domain.model;

/** Tipo de un movimiento: ingreso o retirada. */
public enum TransactionType {
    /** Ingreso: el dinero entra en la cuenta. */
    DEPOSIT,
    /** Retirada: el dinero sale de la cuenta. */
    WITHDRAWAL
}
