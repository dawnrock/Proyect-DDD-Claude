package com.dawnrock.ddd.adapter.in;

import java.time.Clock;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.authentication.WebAuthenticationDetails;
import org.springframework.stereotype.Component;

/**
 * Vincula una identidad de Auth0 pendiente con un usuario local, comprobando una sola vez su usuario y su contraseña
 * con el mismo proveedor limitado en intentos que el inicio de sesión (ADR 0017 y 0024). Contrato:
 * {@code docs/contracts/auth0-web-login.md}. Un vínculo que falla deja el evento de seguridad {@code IDENTITY_LINK_FAILED}
 * (#232, ADR 0031) con su motivo; un bloqueo no, porque ya dejó {@code LOGIN_LOCKED}.
 */
@Component
public class ExternalIdentityLinking {

    private final ThrottledAuthenticationProvider authentication;
    private final ExternalIdentities identities;
    private final SecurityEvents events;
    private final ObjectProvider<Clock> clock;

    /**
     * Crea el vinculador con el proveedor de usuario y contraseña limitado en intentos, las identidades y los eventos.
     *
     * @param authentication proveedor de usuario y contraseña limitado en intentos, el mismo del inicio de sesión
     * @param identities     identidades externas donde se guarda el vínculo
     * @param events         registro de eventos de seguridad donde se anota un vínculo fallido
     * @param clock          el reloj del núcleo; sin él, como en los tests web, el del sistema
     */
    public ExternalIdentityLinking(ThrottledAuthenticationProvider authentication, ExternalIdentities identities,
                                   SecurityEvents events, ObjectProvider<Clock> clock) {
        this.authentication = authentication;
        this.identities = identities;
        this.events = events;
        this.clock = clock;
    }

    /**
     * Comprueba la contraseña del usuario local y vincula la identidad pendiente.
     *
     * @param pending     identidad de Auth0 pendiente de la sesión
     * @param username    usuario local al que se quiere vincular la identidad
     * @param rawPassword contraseña en claro de ese usuario
     * @param clientIp    IP del cliente, para el límite de intentos (la da {@link ClientIpResolver})
     * @return el usuario local, normalizado ({@link Usernames#normalize})
     * @throws org.springframework.security.authentication.BadCredentialsException si el usuario o la contraseña no son
     *                                                                             correctos (cuenta como intento fallido)
     * @throws TooManyLoginAttemptsException si el usuario o la IP están bloqueados
     * @throws IdentityAlreadyLinkedException si el usuario ya tiene otra identidad de Auth0
     * @throws org.springframework.security.core.AuthenticationException si la cuenta local está deshabilitada, bloqueada
     *                                                                    o caducada
     * @throws PendingIdentityExpiredException si la identidad pendiente ha caducado (no cuenta como intento)
     */
    public String link(PendingIdentity pending, String username, String rawPassword, String clientIp) {
        if (pending.isExpired(clock.getIfAvailable(Clock::systemUTC))) {
            throw new PendingIdentityExpiredException(pending.provider());
        }
        UsernamePasswordAuthenticationToken attempt =
                UsernamePasswordAuthenticationToken.unauthenticated(Usernames.normalize(username), rawPassword);
        attempt.setDetails(new WebAuthenticationDetails(clientIp, null));
        try {
            Authentication result = authentication.authenticate(attempt);
            if (result == null) {
                throw new IllegalStateException("El proveedor de autenticación no admite usuario y contraseña");
            }
            identities.link(pending.provider(), pending.subject(), result.getName());
            return result.getName();
        } catch (RuntimeException e) {
            String reason = failureReason(e);
            if (reason != null) {
                events.record(SecurityEvent.IDENTITY_LINK_FAILED, clientIp, reason);
            }
            throw e;
        }
    }

    /** El motivo del evento de un vínculo fallido, o {@code null} si el fallo no deja evento. */
    private static String failureReason(RuntimeException failure) {
        return switch (failure) {
            // El bloqueo ya dejó su evento LOGIN_LOCKED al empezar
            case TooManyLoginAttemptsException ignored -> null;
            case BadCredentialsException ignored -> "bad-credentials";
            // Cuenta local deshabilitada, bloqueada o caducada
            case AuthenticationException ignored -> "account-unusable";
            case IdentityAlreadyLinkedException ignored -> "already-linked";
            default -> null;
        };
    }
}
