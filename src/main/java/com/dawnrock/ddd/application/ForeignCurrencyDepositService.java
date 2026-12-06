package com.dawnrock.ddd.application;

/**
 * Casos de uso del ingreso en otra divisa (#257). Implementa {@link ForeignCurrencyDepositCommands}, lo único que
 * conocen los adaptadores de entrada. Sin anotaciones de Spring: lo construye {@code config}.
 */
public class ForeignCurrencyDepositService implements ForeignCurrencyDepositCommands {

    @Override
    public CurrencyQuoteSummary quote(Caller caller, QuoteDepositCommand command) {
        throw new UnsupportedOperationException("pendiente: backend-dev");
    }

    @Override
    public TransactionSummary deposit(Caller caller, ConvertedDepositCommand command) {
        throw new UnsupportedOperationException("pendiente: backend-dev");
    }
}
