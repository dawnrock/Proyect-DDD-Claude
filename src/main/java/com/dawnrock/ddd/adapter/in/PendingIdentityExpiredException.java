package com.dawnrock.ddd.adapter.in;

import java.util.List;

import com.dawnrock.ddd.domain.model.Translatable;

/**
 * La identidad de Auth0 pendiente de vincular ha caducado ({@link PendingIdentity#VALIDITY}) mientras el cliente
 * escribía su contraseña (ADR 0024). La web lleva a {@code /login?link-expired} para volver a entrar con Auth0.
 * Contrato: {@code docs/contracts/auth0-web-login.md}.
 */
public class PendingIdentityExpiredException extends RuntimeException implements Translatable {

    /** Proveedor de la identidad pendiente que ha caducado. */
    private final String provider;

    /**
     * Crea la excepción para la identidad pendiente de ese proveedor.
     *
     * @param provider el proveedor de la identidad que ha caducado
     */
    public PendingIdentityExpiredException(String provider) {
        super("La identidad pendiente de %s ha caducado: vuelve a entrar".formatted(provider));
        this.provider = provider;
    }

    @Override
    public String messageCode() {
        return "error.identity.pending-expired";
    }

    @Override
    public List<Object> messageArguments() {
        return List.of(provider);
    }
}
