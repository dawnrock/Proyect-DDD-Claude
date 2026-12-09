package com.dawnrock.ddd.adapter.in;

import java.util.List;

import com.dawnrock.ddd.domain.model.Translatable;

/**
 * El usuario local ya tiene vinculada otra identidad del mismo proveedor, o la identidad ya es de otro usuario (ADR
 * 0024). La web lo explica en la página de vinculación. Contrato: {@code docs/contracts/auth0-web-login.md}.
 */
public class IdentityAlreadyLinkedException extends RuntimeException implements Translatable {

    /** Proveedor de la identidad, por ejemplo {@code auth0}. */
    private final String provider;
    /** Usuario local al que no se pudo vincular la identidad. */
    private final String username;

    /**
     * Crea la excepción para el usuario y el proveedor que ya tienen otra vinculación.
     *
     * @param provider proveedor de la identidad, por ejemplo {@code auth0}
     * @param username usuario local al que no se pudo vincular la identidad
     */
    public IdentityAlreadyLinkedException(String provider, String username) {
        super("El usuario %s ya está vinculado a otra cuenta de %s".formatted(username, provider));
        this.provider = provider;
        this.username = username;
    }

    @Override
    public String messageCode() {
        return "error.identity.already-linked";
    }

    /** El usuario y el proveedor, en el orden del texto. */
    @Override
    public List<Object> messageArguments() {
        return List.of(username, provider);
    }
}
