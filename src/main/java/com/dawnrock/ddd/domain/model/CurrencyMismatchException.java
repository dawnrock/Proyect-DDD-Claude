package com.dawnrock.ddd.domain.model;

import java.util.Currency;


public class CurrencyMismatchException extends DomainException {

    public CurrencyMismatchException(Currency expected, Currency found) {
        super("error.currency.mismatch", "La operación esperaba importes en {0}, pero ha recibido {1}",
                expected.getCurrencyCode(), found.getCurrencyCode());
    }
}
