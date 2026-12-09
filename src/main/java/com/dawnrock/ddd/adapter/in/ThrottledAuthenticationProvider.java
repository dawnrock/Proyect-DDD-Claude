package com.dawnrock.ddd.adapter.in;

import java.time.Duration;
import java.util.Optional;

import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.WebAuthenticationDetails;

/**
 * Proveedor de autenticación con límite de intentos (#130, ADR 0017), que envuelve al de usuario y contraseña. Lo usan
 * el inicio de sesión de la web y la emisión de tokens de la API: los dos llegan aquí con la IP en los detalles de la
 * autenticación ({@link WebAuthenticationDetails}).
 *
 * <p>Mientras la pareja usuario e IP, o la IP, están bloqueadas, rechaza con {@link TooManyLoginAttemptsException} sin
 * comprobar la contraseña, aunque sea la correcta. Un usuario que no existe cuenta igual que uno que existe. Antes de
 * todo normaliza el usuario ({@link Usernames}, #157), así que {@code Elber} entra y falla como {@code elber}.
 */
public class ThrottledAuthenticationProvider implements AuthenticationProvider {

    static final String UNKNOWN_IP = "unknown";

    private final AuthenticationProvider delegate;
    private final LoginAttempts attempts;
    private final SecurityEvents events;

    /**
     * Crea el proveedor sobre el de usuario y contraseña, con el registro de intentos y el de eventos de seguridad.
     *
     * @param delegate proveedor que comprueba la contraseña
     * @param attempts intentos de inicio de sesión, con su bloqueo
     * @param events registro de eventos de seguridad
     */
    public ThrottledAuthenticationProvider(AuthenticationProvider delegate, LoginAttempts attempts,
                                           SecurityEvents events) {
        this.delegate = delegate;
        this.attempts = attempts;
        this.events = events;
    }

    @Override
    public Authentication authenticate(Authentication typed) {
        // El usuario no distingue mayúsculas ni espacios alrededor (#157): la base de datos sí los distingue
        Authentication authentication = normalized(typed);
        String username = authentication.getName();
        String ip = ipOf(authentication);
        // Se reserva el intento antes de comprobar la contraseña: una ráfaga simultánea no pasa del límite
        Optional<Duration> locked = attempts.tryAttempt(username, ip);
        if (locked.isPresent()) {
            throw new TooManyLoginAttemptsException(locked.get());
        }
        try {
            Authentication result = delegate.authenticate(authentication);
            attempts.succeeded(username, ip);
            return result;
        } catch (BadCredentialsException e) {
            // Un usuario inexistente también llega como BadCredentialsException (hideUserNotFoundExceptions)
            // Solo el fallo que inicia el bloqueo deja el evento, aunque una ráfaga termine entera bloqueada (#232)
            if (attempts.failed(username, ip)) {
                events.record(SecurityEvent.LOGIN_LOCKED, ip, "too-many-failures");
            }
            throw e;
        } catch (RuntimeException e) {
            // Cuenta deshabilitada, caducada...: no es una contraseña probada, así que no cuenta como fallo
            attempts.released(username, ip);
            throw e;
        }
    }

    @Override
    public boolean supports(Class<?> authentication) {
        return delegate.supports(authentication);
    }

    /**
     * La misma petición de autenticación con el usuario normalizado ({@link Usernames#normalize}) y los mismos detalles
     * (la IP). Solo se rehace la de usuario y contraseña; otra, o una que ya viene normalizada, sigue igual.
     */
    private static Authentication normalized(Authentication authentication) {
        if (!(authentication instanceof UsernamePasswordAuthenticationToken token)
                || !(token.getPrincipal() instanceof String typed)) {
            return authentication;
        }
        String username = Usernames.normalize(typed);
        if (username.equals(typed)) {
            return authentication;
        }
        UsernamePasswordAuthenticationToken result =
                UsernamePasswordAuthenticationToken.unauthenticated(username, token.getCredentials());
        result.setDetails(token.getDetails());
        return result;
    }

    private static String ipOf(Authentication authentication) {
        if (authentication.getDetails() instanceof WebAuthenticationDetails details
                && details.getRemoteAddress() != null) {
            return details.getRemoteAddress();
        }
        return UNKNOWN_IP;
    }
}
