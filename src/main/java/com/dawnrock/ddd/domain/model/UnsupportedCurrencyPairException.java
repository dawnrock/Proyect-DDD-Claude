package com.dawnrock.ddd.domain.model;

import java.util.Currency;

/**
 * R34: solo se cotiza el cambio de una divisa distinta de la de la cuenta y que el proveedor de tipos admite (#257).
 */
public class UnsupportedCurrencyPairException extends DomainException {

    /**
     * Crea el error del cambio de {@code from} a {@code to}, que no se cotiza porque el proveedor no lo admite.
     *
     * @param from divisa de origen
     * @param to   divisa de destino
     */
    public UnsupportedCurrencyPairException(Currency from, Currency to) {
        super("error.currency-pair.unsupported", "No se puede cambiar {0} a {1}", from.getCurrencyCode(),
                to.getCurrencyCode());
    }
}
