package com.dawnrock.ddd.adapter.in;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Locale;

import jakarta.servlet.http.Cookie;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.servlet.LocaleResolver;

/** Cómo se elige el idioma de una petición (#223, ADR 0029): cookie, {@code Accept-Language} y, si no, español. */
class LocaleResolutionTests {

    private static final Locale SPANISH = Locale.of("es");
    private static final Locale ENGLISH = Locale.of("en");
    private static final Locale CATALAN = Locale.of("ca");
    private static final Locale BASQUE = Locale.of("eu");

    @Nested
    @DisplayName("Los idiomas soportados")
    class SupportedLanguages {

        @Test
        @DisplayName("son el español, que va primero y es el idioma por defecto, el inglés, el catalán y el euskera")
        void areSpanishByDefaultEnglishCatalanAndBasque() {
            assertThat(SupportedLocales.all()).containsExactly(SPANISH, ENGLISH, CATALAN, BASQUE);
            assertThat(SupportedLocales.DEFAULT).isEqualTo(SPANISH);
        }

        @Test
        @DisplayName("se reconocen por el idioma, sin mirar el país")
        void areRecognisedByLanguageWhateverTheCountry() {
            assertThat(SupportedLocales.isSupported(Locale.of("en", "GB"))).isTrue();
            assertThat(SupportedLocales.isSupported(Locale.of("fr"))).isFalse();
            assertThat(SupportedLocales.isSupported(null)).isFalse();
        }

        @Test
        @DisplayName("eligen el mejor idioma soportado de Accept-Language, por orden de preferencia")
        void pickTheBestSupportedLanguageOfAcceptLanguage() {
            assertThat(SupportedLocales.bestMatch("en-GB,en;q=0.9")).isEqualTo(ENGLISH);
            assertThat(SupportedLocales.bestMatch("fr-FR,fr;q=0.9,en;q=0.5,es;q=0.3")).isEqualTo(ENGLISH);
            assertThat(SupportedLocales.bestMatch("es-ES")).isEqualTo(SPANISH);
            assertThat(SupportedLocales.bestMatch("ca-ES,ca;q=0.9,es;q=0.8")).isEqualTo(CATALAN);
            assertThat(SupportedLocales.bestMatch("eu-ES,eu;q=0.9,es;q=0.8")).isEqualTo(BASQUE);
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = {"fr", "***", "en;q=abc", "  "})
        @DisplayName("caen en el español si Accept-Language no trae ninguno soportado o está mal formada")
        void fallBackToSpanishWithoutAUsableAcceptLanguage(String acceptLanguage) {
            assertThat(SupportedLocales.bestMatch(acceptLanguage)).isEqualTo(SPANISH);
        }
    }

    @Nested
    @DisplayName("El resolutor de la aplicación")
    class Resolver {

        private LocaleResolver resolver;
        private MockHttpServletRequest request;
        private MockHttpServletResponse response;

        @BeforeEach
        void setUp() {
            resolver = new LocaleConfiguration().localeResolver();
            request = new MockHttpServletRequest();
            response = new MockHttpServletResponse();
        }

        @Test
        @DisplayName("sin cookie ni Accept-Language responde en español")
        void answersInSpanishWithoutCookieOrHeader() {
            assertThat(resolver.resolveLocale(request)).isEqualTo(SPANISH);
        }

        @Test
        @DisplayName("sin cookie usa el mejor idioma soportado de Accept-Language")
        void usesAcceptLanguageWithoutCookie() {
            request.addHeader("Accept-Language", "en-GB,en;q=0.9");

            assertThat(resolver.resolveLocale(request)).isEqualTo(ENGLISH);
        }

        @Test
        @DisplayName("con Accept-Language en un idioma no soportado responde en español")
        void answersInSpanishWithAnUnsupportedAcceptLanguage() {
            request.addHeader("Accept-Language", "fr");

            assertThat(resolver.resolveLocale(request)).isEqualTo(SPANISH);
        }

        @Test
        @DisplayName("la cookie de idioma manda sobre Accept-Language")
        void theLanguageCookieWinsOverAcceptLanguage() {
            request.setCookies(new Cookie(LocaleConfiguration.COOKIE, "en"));
            request.addHeader("Accept-Language", "es");

            assertThat(resolver.resolveLocale(request)).isEqualTo(ENGLISH);
        }

        @ParameterizedTest
        @ValueSource(strings = {"fr", "xx-!!", ""})
        @DisplayName("una cookie con un idioma no soportado o mal formado se ignora y decide Accept-Language")
        void anUnsupportedCookieIsIgnored(String value) {
            request.setCookies(new Cookie(LocaleConfiguration.COOKIE, value));
            request.addHeader("Accept-Language", "en");

            assertThat(resolver.resolveLocale(request)).isEqualTo(ENGLISH);
        }

        @Test
        @DisplayName("al elegir un idioma soportado lo guarda en la cookie, solo con el idioma")
        void choosingASupportedLanguageStoresItInTheCookie() {
            resolver.setLocale(request, response, Locale.of("en", "GB"));

            Cookie cookie = response.getCookie(LocaleConfiguration.COOKIE);
            assertThat(cookie).isNotNull();
            assertThat(cookie.getValue()).isEqualTo("en");
            assertThat(cookie.isHttpOnly()).isTrue();
            assertThat(cookie.getMaxAge()).isEqualTo(365 * 24 * 60 * 60);
            assertThat(cookie.getAttribute("SameSite")).isEqualTo("Lax");
            assertThat(resolver.resolveLocale(request)).isEqualTo(ENGLISH);
        }

        @Test
        @DisplayName("al elegir un idioma no soportado no cambia nada")
        void choosingAnUnsupportedLanguageChangesNothing() {
            request.addHeader("Accept-Language", "en");

            resolver.setLocale(request, response, Locale.of("fr"));

            assertThat(response.getCookie(LocaleConfiguration.COOKIE)).isNull();
            assertThat(resolver.resolveLocale(request)).isEqualTo(ENGLISH);
        }
    }
}
