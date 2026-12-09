package com.dawnrock.ddd.domain.model;

import java.util.Currency;
import java.util.Optional;

/**
 * Puerto de salida: de dónde sale el tipo de cambio de mercado (#257). Lo implementa un adaptador de
 * {@code adapter.out.exchangerate} (un proveedor externo o una tabla fija).
 *
 * <p>Parte del contrato del puerto: si el proveedor no puede responder (tiempo de espera, error de red o del servicio)
 * lanza {@link ExchangeRateUnavailableException}; un par que no publica no es un error, devuelve vacío.
 */
public interface ExchangeRateProvider {

    /**
     * El tipo de mercado vigente: unidades de {@code to} por unidad de {@code from}.
     *
     * @param from divisa de origen
     * @param to   divisa de destino
     * @return el tipo, o vacío si el proveedor no publica ese par
     * @throws ExchangeRateUnavailableException si el proveedor no puede responder
     */
    Optional<ExchangeRate> currentRate(Currency from, Currency to);
}
