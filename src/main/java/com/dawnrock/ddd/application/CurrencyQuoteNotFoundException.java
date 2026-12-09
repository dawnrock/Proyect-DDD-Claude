package com.dawnrock.ddd.application;

import java.util.UUID;

/** No existe la cotización pedida, o es de otra cuenta (#257). La presentación lo traduce a 404. */
public class CurrencyQuoteNotFoundException extends NotFoundException {

    /**
     * Construye el error con la cotización que no se encontró.
     *
     * @param quoteId identificador de la cotización pedida
     */
    public CurrencyQuoteNotFoundException(UUID quoteId) {
        super("error.currency-quote.not-found", "No existe la cotización {0}", quoteId.toString());
    }
}
