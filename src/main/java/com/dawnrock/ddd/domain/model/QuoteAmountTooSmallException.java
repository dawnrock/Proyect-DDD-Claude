package com.dawnrock.ddd.domain.model;

/**
 * R34: no se cotiza un importe que, cambiado al tipo aplicado y redondeado a los decimales de la divisa de la cuenta, se
 * queda en cero (#257): no habría nada que ingresar.
 */
public class QuoteAmountTooSmallException extends DomainException {

    public QuoteAmountTooSmallException(MonetaryAmount original, MonetaryAmount converted) {
        super("error.currency-quote.too-small", "El importe {0} es demasiado pequeño para cambiarlo: serían {1}",
                original.toString(), converted.toString());
    }
}
