package com.dawnrock.ddd.adapter.in.web;

import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.client.oidc.web.logout.OidcClientInitiatedLogoutSuccessHandler;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.web.authentication.logout.LogoutSuccessHandler;
import org.springframework.security.web.authentication.logout.SimpleUrlLogoutSuccessHandler;

/** Dónde acaba el cierre de sesión de la web (ADR 0008, ADR 0024): en el login, pasando por Auth0 si hace falta. */
final class WebLogout {

    private static final String SIGNED_OUT = "/login?logout";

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
}
