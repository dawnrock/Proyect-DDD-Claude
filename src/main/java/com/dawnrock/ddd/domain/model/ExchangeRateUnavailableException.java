package com.dawnrock.ddd.domain.model;

import java.util.List;

/**
 * El proveedor de tipos de cambio no ha podido responder (tiempo de espera, error de red o del servicio). Forma parte
 * del contrato del puerto {@code ExchangeRateProvider} (#257): los adaptadores de entrada no conocen los de salida, así
 * que el error se declara aquí. No es una regla de negocio incumplida, por eso no es una {@link DomainException}: la
 * API responde 503.
 */
public class ExchangeRateUnavailableException extends RuntimeException implements Translatable {

    /**
     * Crea el error con el motivo del fallo y su causa original.
     *
     * @param detail motivo del fallo, que se añade al mensaje
     * @param cause  excepción original que lo provocó
     */
    public ExchangeRateUnavailableException(String detail, Throwable cause) {
        super("El servicio de tipos de cambio no está disponible: " + detail, cause);
    }

    @Override
    public String messageCode() {
        return "error.exchange-rate.unavailable";
    }

    @Override
    public List<Object> messageArguments() {
        return List.of();
    }
}
