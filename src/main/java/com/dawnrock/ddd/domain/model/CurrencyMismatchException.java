package com.dawnrock.ddd.domain.model;

import java.util.Currency;


/**
 * Excepción de dominio: se combinan importes en divisas distintas, o una operación usa una divisa que no es la de la
 * cuenta (R4).
 */
public class CurrencyMismatchException extends DomainException {

    /**
     * Indica que la operación esperaba importes en una divisa y ha recibido otra.
     *
     * @param expected divisa que esperaba la operación
     * @param found    divisa que ha llegado
     */
    public CurrencyMismatchException(Currency expected, Currency found) {
        super("error.currency.mismatch", "La operación esperaba importes en {0}, pero ha recibido {1}",
                expected.getCurrencyCode(), found.getCurrencyCode());
    }
}
