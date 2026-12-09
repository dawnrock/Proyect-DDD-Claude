package com.dawnrock.ddd.domain.model;

import java.util.UUID;

/** R35: una cotización caducada no se puede usar; hay que volver a cotizar (#257). */
public class QuoteExpiredException extends DomainException {

    /**
     * Crea el error de una cotización caducada (R35).
     *
     * @param quoteId id de la cotización caducada
     */
    public QuoteExpiredException(UUID quoteId) {
        super("error.currency-quote.expired", "La cotización {0} ha caducado: vuelve a cotizar", quoteId.toString());
    }
}
