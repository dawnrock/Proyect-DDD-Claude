package com.dawnrock.ddd.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.security.test.context.support.WithMockUser;

import com.dawnrock.ddd.adapter.in.SecuritySupport;
import com.dawnrock.ddd.adapter.in.TestUsers;

/** Página de acceso: las dos puertas y el formulario (#95). */
@WebMvcTest(LoginController.class)
@Import({WebSecurityConfig.class, SecuritySupport.class, TestUsers.class})
class LoginControllerTests {

    @Autowired
    private MockMvc mvc;

    @ParameterizedTest
    @CsvSource({"en-GB, en", "es-ES, es", "fr, es"})
    @DisplayName("El <html> del login declara el idioma de la petición, y el español si no está soportado (#223)")
    void theLoginDeclaresTheLanguageOfTheRequest(String acceptLanguage, String lang) throws Exception {
        mvc.perform(get("/login").header("Accept-Language", acceptLanguage))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("<html lang=\"" + lang + "\"")));
    }

    @Test
    @DisplayName("Con ?blocked, el login muestra el formulario y el aviso de bloqueo con los minutos configurados (#130)")
    void withBlockedTheLoginShowsTheLockoutNotice() throws Exception {
        mvc.perform(get("/login").param("blocked", ""))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("name=\"username\"")))
                .andExpect(content().string(containsString(
                        "Demasiados intentos fallidos. Vuelve a intentarlo dentro de 30 minutos.")))
                .andExpect(content().string(not(containsString("Usuario o contraseña incorrectos"))));
    }

    @Test
    @DisplayName("El login navega con htmx, que no guarda copias de las páginas ni evalúa código ni inyecta estilos (#126, #206)")
    void theLoginNavigatesWithHtmxAndDoesNotCachePages() throws Exception {
        mvc.perform(get("/login").param("form", ""))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("hx-boost=\"true\" hx-swap=\"innerHTML transition:true\"")))
                .andExpect(content().string(containsString("<meta name=\"htmx-config\" content='{\"historyCacheSize\":0,"
                        + "\"refreshOnHistoryMiss\":true,\"includeIndicatorStyles\":false,\"allowEval\":false,"
                        + "\"allowScriptTags\":false,\"attributesToSettle\":[\"class\",\"width\",\"height\"]}'>")));
    }

    @Test
    @DisplayName("Sin parámetros, /login muestra las dos puertas y ningún campo de formulario")
    void withoutParametersLoginShowsBothDoorsAndNoField() throws Exception {
        mvc.perform(get("/login"))
                .andExpect(status().isOk())
                .andExpect(view().name("login"))
                .andExpect(content().string(containsString("Ya soy cliente")))
                .andExpect(content().string(containsString("Quiero ser cliente")))
                .andExpect(content().string(containsString("href=\"/login?form\"")))
                .andExpect(content().string(containsString("href=\"/signup\"")))
                .andExpect(content().string(not(containsString("name=\"username\""))))
                .andExpect(content().string(not(containsString("name=\"password\""))));
    }

    @Test
    @DisplayName("La bienvenida del login va sin cabecera: la A de fondo y, en el centro, «Bienvenido a» con el logo a su lado (el nombre del banco, solo para lectores de pantalla) y las dos puertas (#185)")
    void theLoginWelcomeCentresLogoTitleAndDoorsOverTheBigA() throws Exception {
        mvc.perform(get("/login"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("<div class=\"backdrop\" aria-hidden=\"true\">")))
                .andExpect(content().string(matchesPattern(
                        "(?s).*<h1[^>]*>Bienvenido a<span class=\"visually-hidden\"> monA Bank</span></h1>\\s*"
                                + "<img [^>]*src=\"/brand/monabank-horizontal[^\"]*\\.svg\"[^>]*alt=\"\".*"
                                + "<a class=\"btn-slant btn-slant-rise door\" href=\"/signup\">.*Quiero ser cliente.*"
                                + "<a class=\"btn-slant btn-slant-light door\" href=\"/login\\?form\">.*Ya soy cliente.*")))
                .andExpect(content().string(not(containsString("navbar-brand"))));
    }

    @Test
    @DisplayName("El formulario de acceso también va sobre la A de fondo, con la cabecera y «Entrar» en turquesa (#185)")
    void theLoginFormSitsOverTheBigAWithTheHeader() throws Exception {
        mvc.perform(get("/login").param("form", ""))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("<div class=\"backdrop\" aria-hidden=\"true\">")))
                .andExpect(content().string(containsString("navbar-brand")))
                .andExpect(content().string(matchesPattern(
                        "(?s).*<button class=\"btn-slant btn-slant-rise\" type=\"submit\">Entrar</button>.*")));
    }

    @Test
    @DisplayName("Las puertas del login no llevan iconos: solo su título y la línea que explica cada una (#185)")
    void theLoginDoorsCarryNoIcons() throws Exception {
        mvc.perform(get("/login"))
                .andExpect(status().isOk())
                .andExpect(content().string(not(matchesPattern(
                        "(?s).*<a class=\"btn-slant[^\"]*door\"[^>]*>(?:(?!</a>).)*<svg.*"))))
                .andExpect(content().string(containsString("Abre tu cuenta en tres pasos.")))
                .andExpect(content().string(containsString("Entra con tu usuario y tu contraseña.")));
    }

    @Test
    @DisplayName("Las puertas del login traen la intro de monA Bank oculta, con su lienzo y su script; el formulario, no (#178)")
    void theLoginDoorsBringTheHiddenIntroWithItsCanvasAndScript() throws Exception {
        mvc.perform(get("/login"))
                .andExpect(status().isOk())
                .andExpect(content().string(matchesPattern(
                        "(?s).*<div class=\"splash\" id=\"splash\" role=\"img\" aria-label=\"monA Bank\" hidden>\\s*"
                                + "<canvas aria-hidden=\"true\"></canvas>\\s*</div>.*")))
                .andExpect(content().string(matchesPattern(
                        "(?s).*<script type=\"importmap\" nonce=\"[A-Za-z0-9_-]{22}\">\\{\"imports\":\\{\"brand-geometry\":\"\\\\?/js\\\\?/brand-geometry-[0-9a-f]{32}\\.js\"\\}\\}</script>.*")))
                .andExpect(content().string(matchesPattern(
                        "(?s).*<script type=\"module\" src=\"/js/intro-[0-9a-f]{32}\\.js\"></script>.*")));
        mvc.perform(get("/login").param("form", ""))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("id=\"splash\""))))
                .andExpect(content().string(not(containsString("intro"))));
    }

    @Test
    @DisplayName("En las puertas, la capa de la intro va lo primero del body y la destapa splash.js, sin defer, antes de que se pinte la página (sin script en línea: CSP, #206)")
    void theIntroLayerCoversTheDoorsFromTheFirstPaint() throws Exception {
        mvc.perform(get("/login"))
                .andExpect(status().isOk())
                .andExpect(content().string(matchesPattern(
                        "(?s).*<body[^>]*>\\s*<div class=\"splash\" id=\"splash\"[^>]*>\\s*<canvas[^>]*></canvas>\\s*</div>\\s*"
                                + "<script src=\"/js/splash-[0-9a-f]{32}\\.js\"></script>.*"
                                + "<div class=\"backdrop\".*")));
        mvc.perform(get("/js/splash.js"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("document.readyState === 'loading'")))
                .andExpect(content().string(containsString("splash.hidden = false")));
    }

    @Test
    @DisplayName("Cada petición del login lleva un nonce distinto para su import map (#206)")
    void eachLoginRequestHasItsOwnNonce() throws Exception {
        String first = mvc.perform(get("/login")).andReturn().getResponse().getContentAsString();
        String second = mvc.perform(get("/login")).andReturn().getResponse().getContentAsString();

        assertThat(nonceOf(first)).isNotEqualTo(nonceOf(second));
    }

    private static String nonceOf(String html) {
        java.util.regex.Matcher matcher = java.util.regex.Pattern.compile("<script type=\"importmap\" nonce=\"([^\"]+)\"")
                .matcher(html);
        assertThat(matcher.find()).isTrue();
        return matcher.group(1);
    }

    @Test
    @DisplayName("El script de la intro se sirve como JavaScript, que es lo que exige un módulo (#178)")
    void theIntroScriptIsServedAsJavaScript() throws Exception {
        mvc.perform(get("/js/intro.js"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("text/javascript"));
        mvc.perform(get("/js/brand-geometry.js"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("text/javascript"));
    }

    @Test
    @DisplayName("Con ?form, /login muestra el formulario de acceso con el enlace de vuelta a las puertas")
    void withFormLoginShowsTheFormWithABackLink() throws Exception {
        mvc.perform(get("/login").param("form", ""))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("name=\"username\"")))
                .andExpect(content().string(containsString("name=\"password\"")))
                .andExpect(content().string(containsString("name=\"_csrf\"")))
                .andExpect(content().string(containsString("Entrar")))
                .andExpect(content().string(containsString("href=\"/login\"")))
                .andExpect(content().string(not(containsString("Quiero ser cliente"))))
                .andExpect(content().string(not(containsString("Usuario o contraseña incorrectos"))));
    }

    @Test
    @DisplayName("Con ?error, /login muestra el formulario con el mensaje de credenciales incorrectas")
    void withErrorLoginShowsTheFormWithTheMessage() throws Exception {
        mvc.perform(get("/login").param("error", ""))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Usuario o contraseña incorrectos")))
                .andExpect(content().string(containsString("name=\"username\"")))
                .andExpect(content().string(containsString("href=\"/login\"")));
    }

    @Test
    @DisplayName("Con ?logout, /login muestra el aviso de sesión cerrada junto a las puertas")
    void withLogoutLoginShowsTheNoticeNextToTheDoors() throws Exception {
        mvc.perform(get("/login").param("logout", ""))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Has cerrado la sesión")))
                .andExpect(content().string(containsString("Quiero ser cliente")))
                .andExpect(content().string(not(containsString("name=\"username\""))));
    }

    @Test
    @DisplayName("El usuario del login no se escribe con mayúscula inicial ni con corrector, y se autocompleta (#146)")
    void theLoginUsernameHasNoAutoCapitalisationOrSpellCheck() throws Exception {
        String html = mvc.perform(get("/login").param("form", "")).andReturn().getResponse().getContentAsString();

        assertThat(FieldTags.tag(html, "username"))
                .contains("autocapitalize=\"none\"")
                .contains("spellcheck=\"false\"")
                .contains("autocomplete=\"username\"")
                .contains(" required");
    }

    @Test
    @DisplayName("En inglés, las puertas, el formulario y sus avisos salen en inglés (#225)")
    void inEnglishTheDoorsTheFormAndItsNoticesComeInEnglish() throws Exception {
        mvc.perform(get("/login").header("Accept-Language", "en"))
                .andExpect(content().string(containsString("Welcome to")))
                .andExpect(content().string(containsString("I want to be a customer")))
                .andExpect(content().string(containsString("Open your account in three steps.")))
                .andExpect(content().string(containsString("I am already a customer")))
                .andExpect(content().string(containsString("Sign in with your username and password.")));

        mvc.perform(get("/login").param("form", "").param("blocked", "").param("logout", "")
                        .header("Accept-Language", "en"))
                .andExpect(content().string(containsString(">Username</label>")))
                .andExpect(content().string(containsString(">Password</label>")))
                .andExpect(content().string(containsString("You have signed out")))
                .andExpect(content().string(containsString("Too many failed attempts. Try again in 30 minutes.")))
                .andExpect(content().string(not(containsString("Usuario"))));
    }

    @Test
    @DisplayName("En inglés, el botón de la contraseña dice «Show password» (#225)")
    void inEnglishThePasswordButtonSaysShowPassword() throws Exception {
        mvc.perform(get("/login").param("form", "").header("Accept-Language", "en"))
                .andExpect(content().string(containsString("<span class=\"visually-hidden\">Show password</span>")));
    }

    @Test
    @DisplayName("La contraseña del login tiene el botón «Mostrar contraseña», oculto sin JavaScript (#146)")
    void theLoginPasswordHasTheShowPasswordButton() throws Exception {
        String html = mvc.perform(get("/login").param("form", "")).andReturn().getResponse().getContentAsString();

        FieldTags.assertPasswordToggle(html, "password");
    }

    @Test
    @WithMockUser("ada")
    @DisplayName("El cierre de sesión de la cabecera no se navega con htmx: con Auth0 termina en otro dominio (#196)")
    void theHeaderLogoutFormIsNotBoosted() throws Exception {
        mvc.perform(get("/login").param("form", ""))
                .andExpect(status().isOk())
                .andExpect(content().string(matchesPattern(
                        "(?s).*<form[^>]*action=\"/logout\"[^>]*hx-boost=\"false\"[^>]*>.*|"
                                + "(?s).*<form[^>]*hx-boost=\"false\"[^>]*action=\"/logout\"[^>]*>.*")));
    }
}
