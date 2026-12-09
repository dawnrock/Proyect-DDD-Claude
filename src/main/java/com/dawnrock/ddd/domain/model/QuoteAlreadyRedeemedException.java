package com.dawnrock.ddd.domain.model;

import java.util.UUID;

/** R36: una cotización se usa como mucho una vez (#257). */
public class QuoteAlreadyRedeemedException extends DomainException {

    /**
     * Crea el error de una cotización que ya se canjeó (R36).
     *
     * @param quoteId id de la cotización ya canjeada
     */
    public QuoteAlreadyRedeemedException(UUID quoteId) {
        super("error.currency-quote.redeemed", "La cotización {0} ya se ha usado: vuelve a cotizar",
                quoteId.toString());
    }
}
