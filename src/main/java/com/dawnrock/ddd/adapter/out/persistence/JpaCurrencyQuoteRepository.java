package com.dawnrock.ddd.adapter.out.persistence;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import lombok.RequiredArgsConstructor;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Repository;

import com.dawnrock.ddd.domain.model.CurrencyQuote;
import com.dawnrock.ddd.domain.model.CurrencyQuoteRepository;
import com.dawnrock.ddd.domain.model.QuoteAlreadyRedeemedException;

/**
 * Adaptador de salida JPA del puerto {@link CurrencyQuoteRepository} (#257, ADR 0019): una cotización por fila. Devuelve
 * copias: un cambio en una cotización solo llega a la base al guardarla. Corre dentro de la transacción de la unidad de
 * trabajo.
 *
 * <p>R36 con concurrencia: la fila lleva una versión (bloqueo optimista) y se guarda con {@code flush}, así que el
 * conflicto salta aquí y no al confirmar la transacción. Si otra unidad de trabajo guardó la cotización después de
 * leerla, es que ya la canjeó: se traduce a {@link QuoteAlreadyRedeemedException} y la unidad entera se deshace, sin
 * reintentar (un reintento la encontraría ya canjeada).
 */
@Repository
@RequiredArgsConstructor
class JpaCurrencyQuoteRepository implements CurrencyQuoteRepository {

    private final CurrencyQuoteJpaRepository rows;

    @Override
    public CurrencyQuote save(CurrencyQuote quote) {
        Objects.requireNonNull(quote, "La cotización a guardar es obligatoria");
        CurrencyQuoteEntity entity = rows.findById(quote.id()).orElseGet(() -> new CurrencyQuoteEntity(quote.id()));
        try {
            rows.saveAndFlush(CurrencyQuoteMapper.copyInto(quote, entity));
        } catch (OptimisticLockingFailureException e) {
            throw new QuoteAlreadyRedeemedException(quote.id());
        }
        return quote;
    }

    @Override
    public Optional<CurrencyQuote> findById(UUID id) {
        Objects.requireNonNull(id, "El id de la cotización es obligatorio");
        return rows.findById(id).map(CurrencyQuoteMapper::toDomain);
    }
}
