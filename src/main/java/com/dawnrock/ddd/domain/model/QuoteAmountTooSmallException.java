package com.dawnrock.ddd.domain.model;

/**
 * R34: no se cotiza un importe que, cambiado al tipo aplicado y redondeado a los decimales de la divisa de la cuenta, se
 * queda en cero (#257): no habría nada que ingresar.
 */
public class QuoteAmountTooSmallException extends DomainException {

    /**
     * Crea el error de un importe que, al cambiarlo, se queda en cero (R34).
     *
     * @param original  importe que se quiso cambiar
     * @param converted lo que saldría, redondeado a los decimales de la divisa de la cuenta
     */
    public QuoteAmountTooSmallException(MonetaryAmount original, MonetaryAmount converted) {
        super("error.currency-quote.too-small", "El importe {0} es demasiado pequeño para cambiarlo: serían {1}",
                original.toString(), converted.toString());
    }
}
