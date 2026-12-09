package com.dawnrock.ddd.adapter.in;

import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;

/**
 * Auth0 ha verificado la identidad, pero no está vinculada a ningún usuario local (ADR 0024). La lanza
 * {@link LinkedOidcUserService}; el manejador de fallos del inicio de sesión de la web guarda la {@link #pending()} en
 * la sesión y lleva a {@code /login/link}. Contrato: {@code docs/contracts/auth0-web-login.md}.
 */
public class UnlinkedIdentityException extends OAuth2AuthenticationException {

    /** Código del error OAuth2. */
    public static final String ERROR_CODE = "unlinked_identity";

    /** Identidad verificada por Auth0 que todavía no está vinculada a ningún usuario. */
    private final PendingIdentity pending;

    /**
     * Crea la excepción con la identidad que falta por vincular.
     *
     * @param pending identidad de Auth0 sin usuario local
     */
    public UnlinkedIdentityException(PendingIdentity pending) {
        super(new OAuth2Error(ERROR_CODE), "La identidad de %s no está vinculada a ningún usuario"
                .formatted(pending.provider()));
        this.pending = pending;
    }

    /**
     * Identidad pendiente de vincular, para que la web la guarde en la sesión.
     *
     * @return la identidad de Auth0 sin vincular
     */
    public PendingIdentity pending() {
        return pending;
    }
}
