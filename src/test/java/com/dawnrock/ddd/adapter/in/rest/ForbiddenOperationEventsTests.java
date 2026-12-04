package com.dawnrock.ddd.adapter.in.rest;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.context.request.ServletWebRequest;

import com.dawnrock.ddd.adapter.in.ClientIpResolver;
import com.dawnrock.ddd.adapter.in.ErrorMessages;
import com.dawnrock.ddd.adapter.in.ForbiddenOperationEvents;
import com.dawnrock.ddd.adapter.in.RecordingSecurityEvents;
import com.dawnrock.ddd.adapter.in.RecordingSecurityEvents.Recorded;
import com.dawnrock.ddd.adapter.in.SecurityEvent;
import com.dawnrock.ddd.adapter.in.web.WebExceptionHandler;
import com.dawnrock.ddd.application.ForbiddenOperationException;
import com.dawnrock.ddd.application.NotACustomerException;

/**
 * El evento {@code OPERATION_FORBIDDEN} (#232, ADR 0031): una operación reservada que llega al caso de uso y se rechaza
 * con {@link ForbiddenOperationException} deja un evento con su código de mensaje, en la API y en la web. Otro
 * {@code OperationNotAllowedException}, como {@link NotACustomerException}, no es un evento de seguridad. Las respuestas
 * no cambian.
 */
class ForbiddenOperationEventsTests {

    private final RecordingSecurityEvents events = new RecordingSecurityEvents();
    private final ClientIpResolver clientIps = new ClientIpResolver(List.of());
    private final ForbiddenOperationEvents forbiddenEvents = new ForbiddenOperationEvents(events, clientIps);
    private final RestExceptionHandler rest = new RestExceptionHandler(new ErrorMessages(bundles()), forbiddenEvents);
    private final WebExceptionHandler web = new WebExceptionHandler(forbiddenEvents);

    private static ResourceBundleMessageSource bundles() {
        ResourceBundleMessageSource source = new ResourceBundleMessageSource();
        source.setBasename("i18n/messages");
        source.setDefaultEncoding(StandardCharsets.UTF_8.name());
        source.setFallbackToSystemLocale(false);
        return source;
    }

    private static ServletWebRequest request() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("198.51.100.8");
        return new ServletWebRequest(request);
    }

    @Test
    @DisplayName("En la API, una operación prohibida deja un evento con su código y sigue respondiendo 403")
    void inTheApiAForbiddenOperationLeavesOneEvent() {
        int status = rest.handleNotAllowed(ForbiddenOperationException.openAccounts(), request()).getStatus();

        assertThat(status).isEqualTo(403);
        assertThat(events.recorded())
                .containsExactly(new Recorded(SecurityEvent.OPERATION_FORBIDDEN, "error.forbidden.open-accounts"));
    }

    @Test
    @DisplayName("En la web, una operación prohibida deja un evento con su código y sigue mostrando la página 403")
    void inTheWebAForbiddenOperationLeavesOneEvent() {
        String view = web.handleNotAllowed(ForbiddenOperationException.regenerateAccountNumber(), request(), null,
                new ExtendedModelMap());

        assertThat(view).isEqualTo("error/403");
        assertThat(events.recorded()).containsExactly(
                new Recorded(SecurityEvent.OPERATION_FORBIDDEN, "error.forbidden.regenerate-account-number"));
    }

    @Test
    @DisplayName("Quien no es cliente no deja evento, ni en la API ni en la web")
    void notACustomerLeavesNoEvent() {
        rest.handleNotAllowed(new NotACustomerException("ada"), request());
        web.handleNotAllowed(new NotACustomerException("ada"), request(), null,
                new ExtendedModelMap());

        assertThat(events.recorded()).isEmpty();
    }
}
