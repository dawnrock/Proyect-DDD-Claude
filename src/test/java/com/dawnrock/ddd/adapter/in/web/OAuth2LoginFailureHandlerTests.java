package com.dawnrock.ddd.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;

import com.dawnrock.ddd.adapter.in.ClientIpResolver;
import com.dawnrock.ddd.adapter.in.PendingIdentity;
import com.dawnrock.ddd.adapter.in.SecurityEventsFixture;
import com.dawnrock.ddd.adapter.in.UnlinkedIdentityException;

/**
 * El registro de los fallos del retorno de Auth0 (#199, #232): un evento de seguridad {@code AUTH0_LOGIN_FAILED} con el
 * código del error para poder diagnosticarlo, sin tokens, datos personales ni la IP; una identidad sin vincular no es
 * un fallo y no deja evento.
 */
@ExtendWith(OutputCaptureExtension.class)
class OAuth2LoginFailureHandlerTests {

    private static final String IP = "198.51.100.23";

    private final OAuth2LoginFailureHandler handler =
            new OAuth2LoginFailureHandler(SecurityEventsFixture.withoutAlerts(), new ClientIpResolver(List.of()));

    private static MockHttpServletRequest request() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr(IP);
        return request;
    }

    private static long failureEvents(CapturedOutput output) {
        return output.getAll().lines().filter(line -> line.contains("event=AUTH0_LOGIN_FAILED ")).count();
    }

    @Test
    @DisplayName("Un fallo de OAuth2 deja un evento con su código, sin la descripción ni la IP, y sigue llevando a /login?oauth-error")
    void anOAuth2FailureLeavesOneEventWithItsErrorCode(CapturedOutput output) throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        OAuth2Error error = new OAuth2Error("authorization_request_not_found", "ada@example.com auth0|123", null);

        handler.onAuthenticationFailure(request(), response, new OAuth2AuthenticationException(error));

        assertThat(response.getRedirectedUrl()).isEqualTo("/login?oauth-error");
        assertThat(failureEvents(output)).isEqualTo(1);
        assertThat(output.getAll())
                .contains("reason=authorization_request_not_found")
                .doesNotContain("ada@example.com")
                .doesNotContain("auth0|123")
                .doesNotContain(IP);
    }

    @Test
    @DisplayName("Un fallo sin código de OAuth2 deja un evento con el tipo de la excepción, sin su mensaje")
    void aFailureWithoutAnOAuth2CodeLeavesTheExceptionTypeWithoutItsMessage(CapturedOutput output) throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        handler.onAuthenticationFailure(request(), response, new BadCredentialsException("usuario ada desactivado"));

        assertThat(response.getRedirectedUrl()).isEqualTo("/login?oauth-error");
        assertThat(failureEvents(output)).isEqualTo(1);
        assertThat(output.getAll())
                .contains("reason=BadCredentialsException")
                .doesNotContain("usuario ada desactivado");
    }

    @Test
    @DisplayName("Una identidad sin vincular lleva a /login/link sin dejar ningún evento")
    void anUnlinkedIdentityLeavesNoEvent(CapturedOutput output) throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        PendingIdentity pending = new PendingIdentity("auth0", "auth0|123", "ada@example.com", true, Instant.now());

        handler.onAuthenticationFailure(request(), response, new OAuth2AuthenticationException(
                new OAuth2Error("invalid_user_info_response"), new UnlinkedIdentityException(pending)));

        assertThat(response.getRedirectedUrl()).isEqualTo("/login/link");
        assertThat(failureEvents(output)).isZero();
    }
}
