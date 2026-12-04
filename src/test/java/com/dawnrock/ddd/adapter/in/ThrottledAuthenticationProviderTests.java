package com.dawnrock.ddd.adapter.in;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.authentication.WebAuthenticationDetails;

/** Proveedor de autenticación con límite de intentos (#130, ADR 0017), sobre un delegado simulado. */
class ThrottledAuthenticationProviderTests {

    private static final String IP = "203.0.113.5";

    private StubDelegate delegate;
    private LoginAttempts attempts;
    private ThrottledAuthenticationProvider provider;

    @BeforeEach
    void setUp() {
        delegate = new StubDelegate();
        Clock clock = Clock.fixed(Instant.parse("2026-11-20T10:00:00Z"), ZoneOffset.UTC);
        attempts = new LoginAttempts(new LoginAttemptsProperties(3, 10, Duration.ofMinutes(30)), clock);
        provider = new ThrottledAuthenticationProvider(delegate, attempts, SecurityEventsFixture.withoutAlerts());
    }

    private static Authentication login(String username, String password, String ip) {
        UsernamePasswordAuthenticationToken token = UsernamePasswordAuthenticationToken.unauthenticated(username, password);
        if (ip != null) {
            MockHttpServletRequest request = new MockHttpServletRequest();
            request.setRemoteAddr(ip);
            token.setDetails(new WebAuthenticationDetails(request));
        }
        return token;
    }

    private void failTimes(String username, int times) {
        for (int i = 0; i < times; i++) {
            assertThatExceptionOfType(BadCredentialsException.class)
                    .isThrownBy(() -> provider.authenticate(login(username, "mala", IP)));
        }
    }

    @Test
    @DisplayName("Una contraseña errónea cuenta como fallo y se relanza el error del delegado")
    void aWrongPasswordCountsAsAFailureAndIsRethrown() {
        failTimes("ada", 1);

        assertThat(delegate.calls).isEqualTo(1);
        assertThat(attempts.lockedFor("ada", IP)).isEmpty();
    }

    @Test
    @DisplayName("Un acceso correcto devuelve la autenticación del delegado y reinicia los fallos")
    void aSuccessfulLoginReturnsTheAuthenticationAndResetsTheFailures() {
        failTimes("ada", 2);

        Authentication result = provider.authenticate(login("ada", StubDelegate.PASSWORD, IP));
        failTimes("ada", 2);

        assertThat(result.isAuthenticated()).isTrue();
        assertThat(attempts.lockedFor("ada", IP)).isEmpty();
    }

    @Test
    @DisplayName("Bloqueado, rechaza con el tiempo restante sin comprobar la contraseña, aunque sea la correcta")
    void whenLockedItRejectsWithoutCheckingThePassword() {
        failTimes("ada", 3);
        int callsBefore = delegate.calls;

        assertThatExceptionOfType(TooManyLoginAttemptsException.class)
                .isThrownBy(() -> provider.authenticate(login("ada", StubDelegate.PASSWORD, IP)))
                .satisfies(e -> assertThat(e.retryAfter()).isEqualTo(Duration.ofMinutes(30)));
        assertThat(delegate.calls).isEqualTo(callsBefore);
    }

    @Test
    @DisplayName("Un usuario que no existe se bloquea igual y con el mismo mensaje que uno que existe")
    void aMissingUserIsLockedTheSameWay() {
        failTimes("ada", 3);
        failTimes("nadie", 3);

        AuthenticationException known = catchLock("ada");
        AuthenticationException unknown = catchLock("nadie");

        assertThat(unknown).isInstanceOf(TooManyLoginAttemptsException.class);
        assertThat(unknown.getMessage()).isEqualTo(known.getMessage());
    }

    @Test
    @DisplayName("Diez intentos simultáneos con contraseñas erróneas: solo 3 llegan a comprobar la contraseña")
    void tenConcurrentAttemptsOnlyThreeReachThePasswordCheck() throws Exception {
        CountDownLatch release = new CountDownLatch(1);
        delegate.gate = release;
        ExecutorService pool = Executors.newFixedThreadPool(10);
        try {
            List<Future<Class<?>>> results = new ArrayList<>();
            for (int i = 0; i < 10; i++) {
                results.add(pool.submit(() -> {
                    try {
                        provider.authenticate(login("ada", "mala", IP));
                        return null;
                    } catch (AuthenticationException e) {
                        return e.getClass();
                    }
                }));
            }
            // Los que no reservaron intento terminan ya; los 3 que lo reservaron esperan en el delegado
            Thread.sleep(300);
            release.countDown();
            List<Class<?>> outcomes = new ArrayList<>();
            for (Future<Class<?>> result : results) {
                outcomes.add(result.get(5, TimeUnit.SECONDS));
            }

            assertThat(delegate.calls).isEqualTo(3);
            assertThat(outcomes).filteredOn(TooManyLoginAttemptsException.class::equals).hasSize(7);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    @DisplayName("Un rechazo que no es de credenciales, como una cuenta deshabilitada, no cuenta como fallo")
    void aRejectionThatIsNotAboutCredentialsDoesNotCountAsAFailure() {
        delegate.failure = new DisabledException("Cuenta deshabilitada");

        for (int i = 0; i < 5; i++) {
            assertThatExceptionOfType(DisabledException.class)
                    .isThrownBy(() -> provider.authenticate(login("ada", "mala", IP)));
        }

        assertThat(attempts.lockedFor("ada", IP)).isEmpty();
    }

    @Test
    @DisplayName("Sin detalles de la petición, la IP cuenta como desconocida")
    void withoutDetailsTheIpCountsAsUnknown() {
        assertThatExceptionOfType(BadCredentialsException.class)
                .isThrownBy(() -> provider.authenticate(login("ada", "mala", null)));

        assertThat(attempts.lockedFor("ada", ThrottledAuthenticationProvider.UNKNOWN_IP)).isEmpty();
        assertThat(provider.supports(UsernamePasswordAuthenticationToken.class)).isTrue();
    }

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    @DisplayName("El fallo que llega al límite deja un evento LOGIN_LOCKED y los rechazos posteriores ninguno, sin usuario ni IP")
    void theFailureThatReachesTheLimitLeavesOneEventWithoutUserNorIp(CapturedOutput output) {
        failTimes("ada", 3);
        catchLock("ada");
        catchLock("ada");

        assertThat(lockEvents(output)).isEqualTo(1);
        assertThat(output.getAll()).contains("reason=too-many-failures").doesNotContain("ada").doesNotContain(IP);
    }

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    @DisplayName("Diez intentos simultáneos dejan un único evento LOGIN_LOCKED")
    void tenConcurrentAttemptsLeaveASingleLockEvent(CapturedOutput output) throws Exception {
        tenConcurrentAttemptsOnlyThreeReachThePasswordCheck();

        assertThat(lockEvents(output)).isEqualTo(1);
    }

    private static long lockEvents(CapturedOutput output) {
        return output.getAll().lines().filter(line -> line.contains("event=LOGIN_LOCKED")).count();
    }

    private AuthenticationException catchLock(String username) {
        try {
            provider.authenticate(login(username, "mala", IP));
        } catch (AuthenticationException e) {
            return e;
        }
        throw new AssertionError("Se esperaba un rechazo");
    }

    @Test
    @DisplayName("El delegado recibe el usuario normalizado, con la misma contraseña y la misma IP (#157)")
    void theDelegateGetsTheNormalisedUsernameWithTheSameIp() {
        Authentication result = provider.authenticate(login(" Ada ", StubDelegate.PASSWORD, IP));

        assertThat(result.getName()).isEqualTo("ada");
        assertThat(delegate.received.getName()).isEqualTo("ada");
        assertThat(delegate.received.getCredentials()).isEqualTo(StubDelegate.PASSWORD);
        assertThat(delegate.received.getDetails()).isInstanceOfSatisfying(WebAuthenticationDetails.class,
                details -> assertThat(details.getRemoteAddress()).isEqualTo(IP));
    }

    @Test
    @DisplayName("Los fallos con mayúsculas en el usuario cuentan para el mismo usuario en minúsculas (#157)")
    void failuresWithCapitalsCountForTheSameUser() {
        failTimes("Ada", 2);
        failTimes(" ADA", 1);

        assertThat(attempts.lockedFor("ada", IP)).isPresent();
    }

    /** Delegado que solo acepta la contraseña {@link #PASSWORD} y cuenta sus llamadas. */
    private static final class StubDelegate implements AuthenticationProvider {

        static final String PASSWORD = "demo";

        final AtomicInteger callCount = new AtomicInteger();
        volatile int calls;
        volatile CountDownLatch gate;
        volatile AuthenticationException failure;
        volatile Authentication received;

        @Override
        public Authentication authenticate(Authentication authentication) {
            calls = callCount.incrementAndGet();
            received = authentication;
            if (gate != null) {
                try {
                    gate.await(5, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            if (failure != null) {
                throw failure;
            }
            if (!PASSWORD.equals(authentication.getCredentials())) {
                throw new BadCredentialsException("Bad credentials");
            }
            return UsernamePasswordAuthenticationToken.authenticated(authentication.getName(), null, List.of());
        }

        @Override
        public boolean supports(Class<?> authentication) {
            return UsernamePasswordAuthenticationToken.class.isAssignableFrom(authentication);
        }
    }
}
