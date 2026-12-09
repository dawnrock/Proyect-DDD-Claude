package com.dawnrock.ddd.application;

/**
 * Puerto de entrada del ingreso en otra divisa (#257): cotizar el cambio y, con la cotización vigente, ingresar el
 * importe convertido en la divisa de la cuenta. Contrato: {@code docs/contracts/foreign-currency-deposit.md}. Cada caso
 * de uso recibe quién lo pide ({@link Caller}) y aplica la propiedad de las cuentas (ADR 0008).
 */
public interface ForeignCurrencyDepositCommands {

    /**
     * Cotiza el cambio de {@code command.amount()} en {@code command.currency()} a la divisa de la cuenta: tipo de
     * mercado, margen del banco, tipo aplicado, importe convertido y caducidad. Guarda la cotización.
     *
     * @param caller  quien pide la cotización
     * @param command importe y divisa de origen, y la cuenta
     * @return la cotización guardada, con el tipo aplicado y su caducidad
     * @throws AccountNotFoundException si la cuenta no existe o no es de quien lo pide (y no es administrador)
     * @throws com.dawnrock.ddd.domain.model.UnsupportedCurrencyPairException si la divisa es la de la cuenta o el
     *                                                                         proveedor no tiene ese par (R34)
     * @throws com.dawnrock.ddd.domain.model.ExchangeRateUnavailableException si el proveedor de tipos no responde
     */
    CurrencyQuoteSummary quote(Caller caller, QuoteDepositCommand command);

    /**
     * Ingresa en la cuenta el importe convertido de la cotización, al tipo cotizado, y la marca como usada. El
     * movimiento devuelto lleva {@code conversion} con el importe y la divisa de origen y el tipo aplicado (R37).
     *
     * @param caller  quien pide el ingreso
     * @param command cotización canjeada y cuenta en la que se ingresa
     * @return el movimiento de ingreso, con la conversión
     * @throws AccountNotFoundException si la cuenta no existe o no es de quien lo pide (y no es administrador)
     * @throws CurrencyQuoteNotFoundException si la cotización no existe o es de otra cuenta
     * @throws com.dawnrock.ddd.domain.model.QuoteExpiredException si la cotización ha caducado (R35)
     * @throws com.dawnrock.ddd.domain.model.QuoteAlreadyRedeemedException si la cotización ya se usó (R36)
     */
    TransactionSummary deposit(Caller caller, ConvertedDepositCommand command);
}
