package com.dawnrock.ddd.application;

/**
 * Puerto de entrada de la consulta del libro mayor (#259): los totales por divisa y el total del libro, con el saldo de
 * los depósitos de clientes al lado de la suma de los saldos de las cuentas (R42). Solo para el administrador, gestor
 * del libro mayor (R41). Contrato: {@code docs/contracts/general-ledger.md}.
 */
public interface GeneralLedgerQueries {

    /**
     * Resumen del libro mayor.
     *
     * @throws ForbiddenOperationException si quien lo pide no es administrador
     */
    GeneralLedgerSummary summary(Caller caller);
}
