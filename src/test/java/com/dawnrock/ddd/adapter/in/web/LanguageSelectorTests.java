package com.dawnrock.ddd.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Locale;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.dawnrock.ddd.adapter.in.SecuritySupport;
import com.dawnrock.ddd.adapter.in.SupportedLocales;
import com.dawnrock.ddd.adapter.in.TestUsers;

/**
 * Selector de idioma (#223, ADR 0029): está en la cabecera y en las puertas del login (que no tienen cabecera), una
 * sola vez por página, con un enlace por idioma soportado que lleva las siglas (móvil) y el nombre (desde md).
 */
@WebMvcTest(LoginController.class)
@Import({WebSecurityConfig.class, SecuritySupport.class, TestUsers.class})
class LanguageSelectorTests {

    private static final Pattern SELECTOR = Pattern.compile("<nav class=\"language-selector\"[^>]*>(.*?)</nav>",
            Pattern.DOTALL);
    private static final Pattern LINK = Pattern.compile("<a class=\"language-link\"[^>]*>.*?</a>", Pattern.DOTALL);

    @Autowired
    private MockMvc mvc;

    @Test
    @DisplayName("Las puertas del login, sin cabecera, llevan un único selector con un enlace por idioma soportado")
    void theDoorsCarryOneSelectorWithALinkPerSupportedLanguage() throws Exception {
        String selector = onlySelectorOf(get("/login").header("Accept-Language", "es"));

        assertThat(links(selector)).hasSize(SupportedLocales.all().size());
        for (Locale locale : SupportedLocales.all()) {
            String language = locale.getLanguage();
            assertThat(selector).contains("href=\"?lang=" + language + "\" hreflang=\"" + language + "\" lang=\""
                    + language + "\"");
        }
        assertThat(selector).contains("aria-label=\"Idioma\"");
    }

    @Test
    @DisplayName("Cada enlace lleva las siglas para el móvil y el nombre desde md, y el lector lee el nombre")
    void everyLinkCarriesTheCodeOnMobileAndTheNameFromMd() throws Exception {
        String selector = onlySelectorOf(get("/login").header("Accept-Language", "es"));

        assertThat(selector)
                .contains("aria-label=\"Español\"")
                .contains("<span class=\"d-md-none\" aria-hidden=\"true\">ES</span>"
                        + "<span class=\"d-none d-md-inline\" aria-hidden=\"true\">Español</span>")
                .contains("aria-label=\"English\"")
                .contains("<span class=\"d-md-none\" aria-hidden=\"true\">EN</span>"
                        + "<span class=\"d-none d-md-inline\" aria-hidden=\"true\">English</span>");
    }

    @Test
    @DisplayName("Solo el enlace del idioma activo lleva aria-current")
    void onlyTheActiveLanguageCarriesAriaCurrent() throws Exception {
        String selector = onlySelectorOf(get("/login").header("Accept-Language", "en"));

        assertThat(links(selector)).filteredOn(link -> link.contains("aria-current=\"true\""))
                .singleElement().asString().contains("hreflang=\"en\"");
        assertThat(selector).contains("aria-label=\"Language\"");
    }

    @Test
    @WithMockUser(username = "ada")
    @DisplayName("Con el formulario, el selector va en la cabecera, una sola vez, y cerrar sesión sale en el idioma")
    void withTheFormTheSelectorIsInTheHeaderOnceAndLogoutIsTranslated() throws Exception {
        String page = page(get("/login").param("form", "").header("Accept-Language", "en"));

        assertThat(selectors(page)).hasSize(1);
        assertThat(page).contains("<header class=\"app-header mb-4\">").contains(">Sign out</span>");
        assertThat(page.indexOf("class=\"language-selector\"")).isGreaterThan(page.indexOf("<header"))
                .isLessThan(page.indexOf("</header>"));
    }

    @Test
    @WithMockUser(username = "ada")
    @DisplayName("En español, cerrar sesión dice «Cerrar sesión»")
    void inSpanishLogoutSaysCerrarSesion() throws Exception {
        assertThat(page(get("/login").param("form", "").header("Accept-Language", "es"))).contains(">Cerrar sesión</span>");
    }

    @ParameterizedTest
    @CsvSource({"ca, Vull ser client, Català", "eu, Bezero izan nahi dut, Euskara"})
    @DisplayName("Con ?lang= de los idiomas añadidos en #226, las puertas salen en ese idioma y el selector lo marca")
    void withTheAddedLanguagesTheDoorsAreInThatLanguage(String language, String newCustomerDoor, String name)
            throws Exception {
        String page = page(get("/login").param("lang", language));

        assertThat(page).contains("<html lang=\"" + language + "\"").contains(newCustomerDoor);
        assertThat(links(onlySelectorOf(get("/login").param("lang", language))))
                .filteredOn(link -> link.contains("aria-current=\"true\""))
                .singleElement().asString().contains("hreflang=\"" + language + "\"").contains(name);
    }

    private String onlySelectorOf(MockHttpServletRequestBuilder request) throws Exception {
        List<String> selectors = selectors(page(request));
        assertThat(selectors).hasSize(1);
        return selectors.getFirst();
    }

    private String page(MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    private static List<String> selectors(String page) {
        return SELECTOR.matcher(page).results().map(MatchResult::group).toList();
    }

    private static List<String> links(String selector) {
        return LINK.matcher(selector).results().map(MatchResult::group).toList();
    }
}
