package com.dawnrock.ddd.domain.model;

/** Estado de un movimiento: pendiente, aprobado o rechazado. */
public enum TransactionStatus {
    /** Pendiente: recién creado y todavía sin resolver. */
    PENDING,
    /** Aprobado: el movimiento se ha realizado en la cuenta. */
    APPROVED,
    /** Rechazado: la retirada dejaría la cuenta por debajo de lo permitido; el saldo no cambia. */
    REJECTED
}
