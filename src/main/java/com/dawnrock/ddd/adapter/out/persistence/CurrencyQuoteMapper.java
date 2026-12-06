package com.dawnrock.ddd.adapter.out.persistence;

import java.util.Currency;

import com.dawnrock.ddd.domain.model.CurrencyQuote;
import com.dawnrock.ddd.domain.model.ExchangeRate;
import com.dawnrock.ddd.domain.model.MonetaryAmount;

/**
 * Traduce entre el agregado {@link CurrencyQuote} y su fila (#257). Para leer reconstituye el agregado con
 * {@code reconstitute(...)}, que comprueba que lo guardado es coherente.
 */
final class CurrencyQuoteMapper {

    private CurrencyQuoteMapper() {
    }

    static CurrencyQuote toDomain(CurrencyQuoteEntity entity) {
        Currency original = Currency.getInstance(entity.originalCurrency);
        Currency converted = Currency.getInstance(entity.convertedCurrency);
        return CurrencyQuote.reconstitute(entity.id, entity.accountId,
                new MonetaryAmount(entity.originalAmount, original),
                new ExchangeRate(original, converted, entity.marketRate, entity.rateDate), entity.margin,
                entity.appliedRate, new MonetaryAmount(entity.convertedAmount, converted), entity.quotedAt,
                entity.expiresAt, entity.redeemed);
    }

    /** Copia el estado de la cotización en su fila. */
    static CurrencyQuoteEntity copyInto(CurrencyQuote quote, CurrencyQuoteEntity entity) {
        entity.accountId = quote.accountId();
        entity.originalAmount = quote.originalAmount().amount();
        entity.originalCurrency = quote.originalAmount().currency().getCurrencyCode();
        entity.marketRate = quote.marketRate().rate();
        entity.rateDate = quote.marketRate().date();
        entity.margin = quote.margin();
        entity.appliedRate = quote.appliedRate();
        entity.convertedAmount = quote.convertedAmount().amount();
        entity.convertedCurrency = quote.convertedAmount().currency().getCurrencyCode();
        entity.quotedAt = quote.quotedAt();
        entity.expiresAt = quote.expiresAt();
        entity.redeemed = quote.isRedeemed();
        return entity;
    }
}
