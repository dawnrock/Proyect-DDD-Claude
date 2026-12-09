package com.dawnrock.ddd.application;

import java.util.List;

/**
 * Puerto de entrada de la consulta del libro mayor (#259): los totales por divisa y el total del libro, con el saldo de
 * los depósitos de clientes al lado de la suma de los saldos de las cuentas (R42), y los asientos manuales (#260). Solo
 * para el administrador, gestor del libro mayor (R41). Contratos: {@code docs/contracts/general-ledger.md} y
 * {@code docs/contracts/manual-journal-entries.md}.
 */
public interface GeneralLedgerQueries {

    /**
     * Resumen del libro mayor.
     *
     * @param caller quien consulta
     * @return el libro mayor, con una fila por divisa y el total
     * @throws ForbiddenOperationException si quien lo pide no es administrador
     */
    GeneralLedgerSummary summary(Caller caller);

    /**
     * Los asientos manuales y sus anulaciones, del más reciente al más antiguo (#260).
     *
     * @param caller quien consulta
     * @return los asientos manuales y sus anulaciones
     * @throws ForbiddenOperationException si quien lo pide no es administrador
     */
    List<ManualEntrySummary> manualEntries(Caller caller);
}
