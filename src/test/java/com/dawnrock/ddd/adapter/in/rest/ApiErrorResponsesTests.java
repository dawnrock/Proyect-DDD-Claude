package com.dawnrock.ddd.adapter.in.rest;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.web.servlet.i18n.FixedLocaleResolver;

import com.dawnrock.ddd.adapter.in.AuthProperties;
import com.dawnrock.ddd.adapter.in.ClientIpResolver;
import com.dawnrock.ddd.adapter.in.ErrorMessages;
import com.dawnrock.ddd.adapter.in.RecordingSecurityEvents;
import com.dawnrock.ddd.adapter.in.RecordingSecurityEvents.Recorded;
import com.dawnrock.ddd.adapter.in.SecurityEvent;

/**
 * Los eventos de seguridad de los 401 y 403 de la cadena de la API (#232, ADR 0031): un token no válido o de una
 * identidad sin vincular deja {@code API_TOKEN_REJECTED} y una operación sin el rol, {@code API_ACCESS_DENIED}. Sin
 * token (cualquier rastreador) o con Auth0 caído (disponibilidad) no hay evento. Las respuestas no cambian.
 */
class ApiErrorResponsesTests {

    private final RecordingSecurityEvents events = new RecordingSecurityEvents();
    private final ApiErrorResponses errors = new ApiErrorResponses(new ErrorMessages(bundles()),
            new FixedLocaleResolver(Locale.forLanguageTag("es")), new AuthProperties(true), events,
            new ClientIpResolver(List.of()));

    private static ResourceBundleMessageSource bundles() {
        ResourceBundleMessageSource source = new ResourceBundleMessageSource();
        source.setBasename("i18n/messages");
        source.setDefaultEncoding(StandardCharsets.UTF_8.name());
        source.setFallbackToSystemLocale(false);
        return source;
    }

    private static MockHttpServletRequest request(String uri) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", uri);
        request.setRemoteAddr("198.51.100.7");
        return request;
    }

    @Test
    @DisplayName("Un token no válido deja un evento API_TOKEN_REJECTED con invalid-token y sigue respondiendo 401")
    void anInvalidTokenLeavesOneEvent() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        errors.commence(request("/api/accounts"), response,
                new OAuth2AuthenticationException(new OAuth2Error("invalid_token")));

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(events.recorded()).containsExactly(new Recorded(SecurityEvent.API_TOKEN_REJECTED, "invalid-token"));
    }

    @Test
    @DisplayName("Un token de una identidad sin vincular deja un evento API_TOKEN_REJECTED con unlinked-identity")
    void anUnlinkedIdentityLeavesOneEvent() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        errors.commence(request("/api/accounts"), response, new UnlinkedAccessTokenException());

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(events.recorded())
                .containsExactly(new Recorded(SecurityEvent.API_TOKEN_REJECTED, "unlinked-identity"));
    }

    @Test
    @DisplayName("Sin token o con Auth0 caído no hay evento")
    void noTokenOrAuth0DownLeaveNoEvent() throws Exception {
        MockHttpServletResponse unauthenticated = new MockHttpServletResponse();
        MockHttpServletResponse unavailable = new MockHttpServletResponse();

        errors.commence(request("/api/accounts"), unauthenticated, new InsufficientAuthenticationException("sin token"));
        errors.commence(request("/api/accounts"), unavailable, new Auth0UnavailableException(new IllegalStateException()));

        assertThat(unauthenticated.getStatus()).isEqualTo(401);
        assertThat(unavailable.getStatus()).isEqualTo(503);
        assertThat(events.recorded()).isEmpty();
    }

    @Test
    @DisplayName("Sin el rol de administrador deja un evento API_ACCESS_DENIED con el código de la operación y responde 403")
    void aMissingRoleLeavesOneEventWithTheOperationCode() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        errors.handle(request("/api/accounts/x/account-number"), response, new AccessDeniedException("denegado"));

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(events.recorded()).containsExactly(
                new Recorded(SecurityEvent.API_ACCESS_DENIED, "error.forbidden.regenerate-account-number"));
    }

    @Test
    @DisplayName("Un 403 en /api/bank deja el evento del libro mayor")
    void aForbiddenBankPathLeavesTheGeneralLedgerEvent() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        errors.handle(request("/api/bank/general-ledger"), response, new AccessDeniedException("denegado"));

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(events.recorded()).containsExactly(
                new Recorded(SecurityEvent.API_ACCESS_DENIED, "error.forbidden.general-ledger"));
    }
}
