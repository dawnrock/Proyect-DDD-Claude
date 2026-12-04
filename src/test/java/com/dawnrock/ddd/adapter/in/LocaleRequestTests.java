package com.dawnrock.ddd.adapter.in;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.Cookie;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import com.dawnrock.ddd.adapter.in.web.WebSecurityConfig;

/**
 * El idioma que ve un controlador en una petición real (#223): el de {@code ?lang=}, el de la cookie o el de
 * {@code Accept-Language}, y si no, el español. Un controlador solo de prueba devuelve el idioma de la petición.
 */
@WebMvcTest(LocaleRequestTests.LocaleEchoController.class)
@Import({LocaleRequestTests.LocaleEchoController.class, WebSecurityConfig.class, SecuritySupport.class,
        TestUsers.class})
@WithMockUser
class LocaleRequestTests {

    private static final String ECHO = "/test/locale";

    @Autowired
    private MockMvc mvc;

    @Test
    @DisplayName("Con Accept-Language en inglés, el controlador trabaja en inglés")
    void withEnglishAcceptLanguageTheControllerWorksInEnglish() throws Exception {
        mvc.perform(get(ECHO).header("Accept-Language", "en-US,en;q=0.9"))
                .andExpect(status().isOk())
                .andExpect(content().string("en"));
    }

    @Test
    @DisplayName("Sin cabecera ni cookie, el controlador trabaja en español")
    void withoutHeaderOrCookieTheControllerWorksInSpanish() throws Exception {
        mvc.perform(get(ECHO))
                .andExpect(status().isOk())
                .andExpect(content().string("es"));
    }

    @Test
    @DisplayName("Con un Accept-Language mal formado responde 200 en español, sin errores")
    void aMalformedAcceptLanguageAnswersInSpanishWithoutErrors() throws Exception {
        mvc.perform(get(ECHO).header("Accept-Language", "***;q=x,"))
                .andExpect(status().isOk())
                .andExpect(content().string("es"));
    }

    @Test
    @DisplayName("Con ?lang=en trabaja en inglés y lo guarda en la cookie de idioma")
    void withLangParameterItWorksInEnglishAndStoresTheCookie() throws Exception {
        mvc.perform(get(ECHO).param(LocaleConfiguration.PARAM, "en").header("Accept-Language", "es"))
                .andExpect(status().isOk())
                .andExpect(content().string("en"))
                .andExpect(cookie().value(LocaleConfiguration.COOKIE, "en"))
                .andExpect(cookie().httpOnly(LocaleConfiguration.COOKIE, true))
                .andExpect(cookie().sameSite(LocaleConfiguration.COOKIE, "Lax"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"ca", "eu"})
    @DisplayName("Con ?lang= de los idiomas añadidos en #226 trabaja en ese idioma y lo guarda en la cookie")
    void withLangParameterOfTheAddedLanguagesItWorksInThatLanguage(String language) throws Exception {
        mvc.perform(get(ECHO).param(LocaleConfiguration.PARAM, language))
                .andExpect(status().isOk())
                .andExpect(content().string(language))
                .andExpect(cookie().value(LocaleConfiguration.COOKIE, language));
    }

    @Test
    @DisplayName("Con ?lang= de un idioma no soportado lo ignora y no guarda la cookie")
    void anUnsupportedLangParameterIsIgnored() throws Exception {
        mvc.perform(get(ECHO).param(LocaleConfiguration.PARAM, "fr"))
                .andExpect(status().isOk())
                .andExpect(content().string("es"))
                .andExpect(cookie().doesNotExist(LocaleConfiguration.COOKIE));
    }

    @Test
    @DisplayName("Con solo la cookie de idioma, las peticiones siguientes trabajan en ese idioma")
    void theCookieAloneKeepsTheLanguage() throws Exception {
        mvc.perform(get(ECHO).cookie(new Cookie(LocaleConfiguration.COOKIE, "en")))
                .andExpect(status().isOk())
                .andExpect(content().string("en"));
    }

    /** Controlador solo de prueba: devuelve el idioma con el que trabaja la petición. */
    @RestController
    static class LocaleEchoController {

        @GetMapping(ECHO)
        String locale() {
            return LocaleContextHolder.getLocale().toLanguageTag();
        }
    }
}
