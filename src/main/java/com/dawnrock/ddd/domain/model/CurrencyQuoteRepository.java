package com.dawnrock.ddd.domain.model;

import java.util.Optional;
import java.util.UUID;

/**
 * Puerto de salida del agregado {@link CurrencyQuote} (#257): guarda y recupera cotizaciones, sin saber dónde. Lo
 * implementa un adaptador de {@code adapter.out.persistence}.
 *
 * <p>Contrato común a cualquier implementación: {@code CurrencyQuoteRepositoryContract} (tests).
 */
public interface CurrencyQuoteRepository {

    /**
     * Guarda la cotización, o la sustituye si ya existe una con su id (por ejemplo, al marcarla como usada).
     *
     * @param quote cotización a guardar
     * @return la cotización tal como quedó guardada
     * @throws NullPointerException si la cotización es nula
     * @throws QuoteAlreadyRedeemedException si otra unidad de trabajo la guardó usada antes (R36: bloqueo optimista en la
     *     base de datos); la que pierde la carrera deshace todo
     */
    CurrencyQuote save(CurrencyQuote quote);

    /**
     * Busca una cotización por su id.
     *
     * @param id identificador de la cotización
     * @return la cotización, o vacío si no existe ninguna con ese id
     * @throws NullPointerException si el id es nulo
     */
    Optional<CurrencyQuote> findById(UUID id);
}
