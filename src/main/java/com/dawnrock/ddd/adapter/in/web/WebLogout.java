package com.dawnrock.ddd.adapter.in.web;

import java.util.Objects;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.HttpMethod;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.client.oidc.web.logout.OidcClientInitiatedLogoutSuccessHandler;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.authentication.logout.LogoutSuccessHandler;
import org.springframework.security.web.authentication.logout.SimpleUrlLogoutSuccessHandler;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;
import org.springframework.web.util.UriComponentsBuilder;

import com.dawnrock.ddd.adapter.in.ExternalIdentities;

/** Dónde acaba el cierre de sesión de la web (ADR 0008, ADR 0024): en el login, pasando por Auth0 si hace falta. */
final class WebLogout {

    private static final String SIGNED_OUT = "/login?logout";
    private static final RequestMatcher SIGN_OUT = PathPatternRequestMatcher.withDefaults()
            .matcher(HttpMethod.POST, "/logout");

    private final ClientRegistrationRepository registrations;

    /** @param registrations registros de cliente de Auth0, o {@code null} si la aplicación no los tiene */
    WebLogout(ClientRegistrationRepository registrations) {
        this.registrations = registrations;
    }

    /**
     * Tras cerrar la sesión: la de Auth0 ({@link OAuth2AuthenticationToken}) también cierra la sesión en Auth0, que
     * vuelve a {@code {baseUrl}/login?logout}; cualquier otra va directa a {@code /login?logout}.
     */
    LogoutSuccessHandler success() {
        SimpleUrlLogoutSuccessHandler local = new SimpleUrlLogoutSuccessHandler();
        local.setDefaultTargetUrl(SIGNED_OUT);
        if (registrations == null) {
            return local;
        }
        OidcClientInitiatedLogoutSuccessHandler auth0 = new OidcClientInitiatedLogoutSuccessHandler(registrations);
        auth0.setPostLogoutRedirectUri("{baseUrl}" + SIGNED_OUT);
        return (request, response, authentication) -> {
            if (authentication instanceof OAuth2AuthenticationToken) {
                auth0.onLogoutSuccess(request, response, authentication);
            } else {
                local.onLogoutSuccess(request, response, authentication);
            }
        };
    }

    /**
     * Cerrar una sesión que ya ha caducado (#294). El token CSRF vivía en ella, así que Spring Security rechaza la
     * petición antes de cerrar nada; en vez de la página 403, se cierra también la sesión de Auth0, que puede seguir
     * abierta, y se acaba en el login.
     *
     * <p>Solo si nadie ha iniciado sesión: una sesión viva no se cierra sin su token. Sin nadie dentro da igual que el token
     * falte o que sea el de la sesión antigua, porque otra pestaña haya abierto ya una nueva.
     *
     * @param otherwise lo que reciben las demás denegaciones, y también las peticiones de htmx, que no pueden seguir una
     *                  redirección a Auth0
     */
    AccessDeniedHandler ofExpiredSession(AccessDeniedHandler otherwise) {
        return (request, response, denied) -> {
            if (isSignOutOfExpiredSession(request, denied)) {
                response.sendRedirect(signedOutUrl(request));
            } else {
                otherwise.handle(request, response, denied);
            }
        };
    }

    private static boolean isSignOutOfExpiredSession(HttpServletRequest request, AccessDeniedException denied) {
        return denied instanceof CsrfException
                && SecurityContextHolder.getContext().getAuthentication() == null
                && SIGN_OUT.matches(request)
                && !HtmxLoginRedirect.isHtmx(request);
    }

    /**
     * El cierre de sesión de Auth0 o, sin Auth0, el login. El {@code id_token_hint} se ha perdido con la sesión: en su
     * lugar va el {@code client_id}, y Auth0 pide al usuario que confirme.
     */
    private String signedOutUrl(HttpServletRequest request) {
        ClientRegistration auth0 = registrations == null
                ? null : registrations.findByRegistrationId(ExternalIdentities.AUTH0);
        if (auth0 == null) {
            return request.getContextPath() + SIGNED_OUT;
        }
        Object endSession = Objects.requireNonNull(
                auth0.getProviderDetails().getConfigurationMetadata().get("end_session_endpoint"),
                "El registro de Auth0 no tiene end_session_endpoint");
        String returnTo = ServletUriComponentsBuilder.fromContextPath(request).toUriString() + SIGNED_OUT;
        return UriComponentsBuilder.fromUriString(endSession.toString())
                .queryParam("client_id", "{clientId}")
                .queryParam("post_logout_redirect_uri", "{returnTo}")
                .encode()
                .buildAndExpand(auth0.getClientId(), returnTo)
                .toUriString();
    }
}
