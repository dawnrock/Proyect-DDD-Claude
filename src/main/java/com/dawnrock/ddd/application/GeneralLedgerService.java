package com.dawnrock.ddd.application;

/**
 * Casos de uso del libro mayor (#259): registrar los movimientos y los cambios de divisa, y consultarlo. Contrato:
 * {@code docs/contracts/general-ledger.md}. Sin anotaciones de Spring: lo construye {@code config}.
 */
public class GeneralLedgerService implements GeneralLedgerQueries {

    @Override
    public GeneralLedgerSummary summary(Caller caller) {
        throw new UnsupportedOperationException("pendiente: backend-dev");
    }
}
