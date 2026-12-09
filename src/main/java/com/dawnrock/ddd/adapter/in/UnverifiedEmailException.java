package com.dawnrock.ddd.adapter.in;

import java.util.List;

import com.dawnrock.ddd.domain.model.Translatable;

/**
 * El alta con Auth0 llega con un correo que Auth0 no ha verificado ({@code email_verified}), o sin correo (#233, ADR
 * 0024): el cliente tiene que confirmarlo desde el mensaje de Auth0 y volver a entrar. Contrato:
 * {@code docs/contracts/auth0-sign-up.md}.
 */
public class UnverifiedEmailException extends RuntimeException implements Translatable {

    /** Nombre del proveedor de identidad que envía el mensaje de confirmación. */
    private final String provider;

    /**
     * Crea la excepción para ese proveedor.
     *
     * @param provider nombre del proveedor de identidad
     */
    public UnverifiedEmailException(String provider) {
        super("Confirma tu correo desde el mensaje de %s y vuelve a entrar para darte de alta".formatted(provider));
        this.provider = provider;
    }

    @Override
    public String messageCode() {
        return "error.identity.unverified-email";
    }

    @Override
    public List<Object> messageArguments() {
        return List.of(provider);
    }
}
