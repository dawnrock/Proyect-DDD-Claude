package com.dawnrock.ddd.adapter.in.web;

import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Vida máxima de la sesión web (#290, ADR 0008): invalida la que la ha alcanzado, aunque tenga actividad. Así, una cookie
 * de sesión robada no sirve para siempre.
 *
 * <p>Va antes de que Spring Security lea la sesión: el resto de la cadena ve una petición anónima y responde como con
 * cualquier sesión caducada ({@link HtmxLoginRedirect}). Cuenta desde que el servidor creó la sesión, instante que se
 * conserva cuando el inicio de sesión le cambia el identificador. No es un bean, para que Spring Boot no lo registre
 * también fuera de la cadena web.
 */
final class SessionLifetimeFilter extends OncePerRequestFilter {

    private final Duration maxLifetime;
    private final Clock clock;

    SessionLifetimeFilter(SessionLifetimeProperties properties, Clock clock) {
        super();
        this.maxLifetime = properties.maxLifetime();
        this.clock = clock;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        HttpSession session = request.getSession(false);
        if (session != null) {
            invalidateIfTooOld(session);
        }
        chain.doFilter(request, response);
    }

    private void invalidateIfTooOld(HttpSession session) {
        try {
            Instant end = Instant.ofEpochMilli(session.getCreationTime()).plus(maxLifetime);
            if (!clock.instant().isBefore(end)) {
                session.invalidate();
            }
        } catch (IllegalStateException e) {
            // Otra petición simultánea de la misma sesión la ha invalidado antes: ya no hay nada que cerrar
            logger.debug("La sesión ya estaba invalidada", e);
        }
    }
}
