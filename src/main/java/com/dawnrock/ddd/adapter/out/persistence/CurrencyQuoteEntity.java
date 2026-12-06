package com.dawnrock.ddd.adapter.out.persistence;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/**
 * Fila de una cotización de cambio (#257). No es el agregado: {@link CurrencyQuoteMapper} traduce entre las dos.
 */
@Entity
@Table(name = "currency_quote")
class CurrencyQuoteEntity {

    @Id
    UUID id;
    UUID accountId;
    BigDecimal originalAmount;
    String originalCurrency;
    BigDecimal marketRate;
    LocalDate rateDate;
    BigDecimal margin;
    BigDecimal appliedRate;
    BigDecimal convertedAmount;
    String convertedCurrency;
    Instant quotedAt;
    Instant expiresAt;
    boolean redeemed;

    /**
     * Bloqueo optimista (R36): si otra unidad de trabajo guardó la cotización después de leerla, guardarla falla en vez
     * de canjearla dos veces.
     */
    @Version
    long version;

    protected CurrencyQuoteEntity() {
    }

    CurrencyQuoteEntity(UUID id) {
        this.id = id;
    }
}
