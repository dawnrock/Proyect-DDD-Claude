package com.dawnrock.ddd.adapter.out.persistence;

import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import com.dawnrock.ddd.domain.model.CurrencyQuote;
import com.dawnrock.ddd.domain.model.CurrencyQuoteRepository;

/**
 * Solo para tests (#257, ADR 0019): la aplicación usa el adaptador JPA. Cumple el mismo contrato del puerto
 * {@link CurrencyQuoteRepository}. Guarda referencias, no copias: los casos de uso deben llamar siempre a {@code save}
 * después de canjear una cotización.
 */
class InMemoryCurrencyQuoteRepository implements CurrencyQuoteRepository {

    private final Map<UUID, CurrencyQuote> quotes = new ConcurrentHashMap<>();

    @Override
    public CurrencyQuote save(CurrencyQuote quote) {
        Objects.requireNonNull(quote, "La cotización a guardar es obligatoria");
        quotes.put(quote.id(), quote);
        return quote;
    }

    @Override
    public Optional<CurrencyQuote> findById(UUID id) {
        Objects.requireNonNull(id, "El id de la cotización es obligatorio");
        return Optional.ofNullable(quotes.get(id));
    }
}
