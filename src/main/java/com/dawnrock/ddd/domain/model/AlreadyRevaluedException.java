package com.dawnrock.ddd.domain.model;

import java.time.LocalDate;
import java.util.Currency;

/**
 * R46: una divisa se revaloriza como mucho una vez por fecha del tipo (#261). La lanza el puerto
 * {@link JournalEntryRepository} al guardar una revalorización cuya fuente ya está asentada, también si dos pasadas la
 * guardan a la vez. No llega a los adaptadores de entrada: el caso de uso la cuenta como «ya revalorizada», por eso no es
 * una {@link DomainException} con mensaje para el usuario.
 */
public final class AlreadyRevaluedException extends RuntimeException {

    /**
     * Crea la excepción con la divisa y la fecha del tipo que ya la revalorizó.
     *
     * @param currency divisa que ya está revalorizada
     * @param rateDate fecha del tipo con el que se revalorizó
     */
    public AlreadyRevaluedException(Currency currency, LocalDate rateDate) {
        super("La divisa %s ya está revalorizada con el tipo del %s".formatted(currency.getCurrencyCode(), rateDate));
    }
}
