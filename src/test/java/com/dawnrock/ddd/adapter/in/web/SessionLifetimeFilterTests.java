package com.dawnrock.ddd.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import jakarta.servlet.ServletException;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

/** Vida máxima de la sesión web (#290, ADR 0008): cuenta desde que se creó, aunque la sesión tenga actividad. */
class SessionLifetimeFilterTests {

    private static final Duration MAX_LIFETIME = Duration.ofHours(8);

    private final MockHttpSession session = new MockHttpSession();
    private final MockHttpServletRequest request = new MockHttpServletRequest("GET", "/");
    private final MockFilterChain chain = new MockFilterChain();

    @Test
    @DisplayName("Una sesión que aún no llega a su vida máxima se conserva")
    void aSessionBelowItsMaximumLifetimeIsKept() throws Exception {
        request.setSession(session);

        filterWhenTheSessionHasLived(MAX_LIFETIME.minusMillis(1));

        assertThat(session.isInvalid()).isFalse();
        assertThat(chain.getRequest()).isNotNull();
    }

    @Test
    @DisplayName("Una sesión que llega a su vida máxima se invalida y la petición sigue sin ella")
    void aSessionAtItsMaximumLifetimeIsInvalidated() throws Exception {
        request.setSession(session);

        filterWhenTheSessionHasLived(MAX_LIFETIME);

        assertThat(session.isInvalid()).isTrue();
        assertThat(request.getSession(false)).isNull();
        assertThat(chain.getRequest()).isNotNull();
    }

    @Test
    @DisplayName("Una petición sin sesión sigue sin que se cree ninguna")
    void aRequestWithoutSessionDoesNotCreateOne() throws Exception {
        filterWhenTheSessionHasLived(MAX_LIFETIME);

        assertThat(request.getSession(false)).isNull();
        assertThat(chain.getRequest()).isNotNull();
    }

    @Test
    @DisplayName("Si otra petición simultánea ya ha invalidado la sesión, esta sigue sin fallar")
    void aSessionAlreadyInvalidatedByAnotherRequestDoesNotFail() throws Exception {
        request.setSession(new MockHttpSession() {
            @Override
            public void invalidate() {
                super.invalidate();
                throw new IllegalStateException("La sesión ya estaba invalidada");
            }
        });

        filterWhenTheSessionHasLived(MAX_LIFETIME.plusMinutes(1));

        assertThat(chain.getRequest()).isNotNull();
    }

    @Test
    @DisplayName("Sin configurar, la vida máxima es de 8 horas")
    void theDefaultMaximumLifetimeIsEightHours() {
        assertThat(new SessionLifetimeProperties(null).maxLifetime()).isEqualTo(Duration.ofHours(8));
    }

    @ParameterizedTest
    @ValueSource(strings = {"PT0S", "PT-1H"})
    @DisplayName("Una vida máxima que no es positiva se rechaza al arrancar")
    void aMaximumLifetimeThatIsNotPositiveIsRejected(Duration maxLifetime) {
        assertThatExceptionOfType(IllegalStateException.class)
                .isThrownBy(() -> new SessionLifetimeProperties(maxLifetime));
    }

    private void filterWhenTheSessionHasLived(Duration age) throws ServletException, IOException {
        Clock clock = Clock.fixed(Instant.ofEpochMilli(session.getCreationTime()).plus(age), ZoneOffset.UTC);
        new SessionLifetimeFilter(new SessionLifetimeProperties(MAX_LIFETIME), clock)
                .doFilter(request, new MockHttpServletResponse(), chain);
    }
}
