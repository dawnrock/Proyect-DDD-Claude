package com.dawnrock.ddd.adapter.out.persistence;

import java.math.BigDecimal;

import jakarta.persistence.Embeddable;

/**
 * Fila de una línea de asiento (#259): se embebe en {@link JournalEntryEntity}, que la guarda en su tabla y en orden.
 */
@Embeddable
class JournalLineEntity {

    String ledgerAccount;
    String side;
    BigDecimal amount;
    String currency;
    BigDecimal foreignAmount;
    String foreignCurrency;

    protected JournalLineEntity() {
    }
}
