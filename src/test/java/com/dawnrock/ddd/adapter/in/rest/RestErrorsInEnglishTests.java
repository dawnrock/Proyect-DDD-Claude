package com.dawnrock.ddd.adapter.in.rest;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.ParameterizedTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import com.dawnrock.ddd.adapter.in.SecuritySupport;
import com.dawnrock.ddd.adapter.in.TestUsers;
import com.dawnrock.ddd.adapter.in.rest.support.FailingTestController;

/**
 * Los errores de la API en el idioma de {@code Accept-Language} (#224, ADR 0029): título y detalle traducidos y la
 * propiedad {@code code}, estable para los clientes. Sin cabecera, los mismos textos en español de siempre (los fija
 * {@link RestExceptionHandlerTests}) más {@code code}.
 */
@WebMvcTest(FailingTestController.class)
@Import({ApiSecurityConfig.class, SecuritySupport.class, TestUsers.class})
class RestErrorsInEnglishTests {

    private static final String ENGLISH = "en";

    @Autowired
    private MockMvc mvc;

    @Nested
    @DisplayName("En los idiomas añadidos en #226")
    class InTheAddedLanguages {

        @ParameterizedTest(name = "{0}")
        @CsvSource(delimiter = '|', value = {
                "ca | Recurs inexistent  | No existeix el compte 11111111-2222-3333-4444-555555555555",
                "eu | Baliabidea ez dago | 11111111-2222-3333-4444-555555555555 kontua ez dago"})
        @DisplayName("una cuenta inexistente da un 404 en ese idioma, con el mismo código")
        void aMissingAccountGivesA404InThatLanguage(String language, String title, String detail) throws Exception {
            mvc.perform(get("/test/errors/account-not-found").header("Accept-Language", language))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.title").value(title))
                    .andExpect(jsonPath("$.detail").value(detail))
                    .andExpect(jsonPath("$.code").value("error.account.not-found"));
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource(delimiter = '|', value = {
                "ca | Regla de negoci incomplerta | El dipòsit inicial de 10.00 EUR no arriba al mínim exigit de 50.00 EUR",
                "eu | Negozio-araua ez da bete    | Hasierako gordailua (10.00 EUR) ez da iristen eskatutako gutxienekora (50.00 EUR)"})
        @DisplayName("una regla de negocio incumplida da un 422 en ese idioma, con sus datos en el orden del idioma")
        void aBrokenBusinessRuleGivesA422InThatLanguage(String language, String title, String detail) throws Exception {
            mvc.perform(get("/test/errors/insufficient-deposit").header("Accept-Language", language + "-ES"))
                    .andExpect(status().isUnprocessableContent())
                    .andExpect(jsonPath("$.title").value(title))
                    .andExpect(jsonPath("$.detail").value(detail))
                    .andExpect(jsonPath("$.code").value("error.initial-deposit.insufficient"));
        }
    }

    @Nested
    @DisplayName("En inglés")
    class InEnglish {

        @Test
        @DisplayName("una regla de negocio incumplida da un 422 traducido con el código del error")
        void aBrokenBusinessRuleGivesATranslated422WithTheErrorCode() throws Exception {
            mvc.perform(get("/test/errors/insufficient-deposit").header("Accept-Language", ENGLISH))
                    .andExpect(status().isUnprocessableContent())
                    .andExpect(jsonPath("$.title").value("Business rule violated"))
                    .andExpect(jsonPath("$.detail").value(
                            "The initial deposit of 10.00 EUR does not reach the required minimum of 50.00 EUR"))
                    .andExpect(jsonPath("$.code").value("error.initial-deposit.insufficient"));
        }

        @Test
        @DisplayName("una cuenta inexistente da un 404 traducido")
        void aMissingAccountGivesATranslated404() throws Exception {
            mvc.perform(get("/test/errors/account-not-found").header("Accept-Language", ENGLISH))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.title").value("Resource not found"))
                    .andExpect(jsonPath("$.detail").value("Account 11111111-2222-3333-4444-555555555555 does not exist"))
                    .andExpect(jsonPath("$.code").value("error.account.not-found"));
        }

        @Test
        @DisplayName("una operación reservada a administradores da un 403 traducido")
        void anAdminOnlyOperationGivesATranslated403() throws Exception {
            mvc.perform(get("/test/errors/forbidden").header("Accept-Language", ENGLISH))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.title").value("Access denied"))
                    .andExpect(jsonPath("$.detail").value("Only an administrator can open accounts"))
                    .andExpect(jsonPath("$.code").value("error.forbidden.open-accounts"));
        }

        @Test
        @DisplayName("un valor que rechaza el dominio da un 400 traducido")
        void aValueTheDomainRejectsGivesATranslated400() throws Exception {
            mvc.perform(get("/test/errors/invalid-value").header("Accept-Language", ENGLISH))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.title").value("Invalid request"))
                    .andExpect(jsonPath("$.detail").value("The document must be a DNI or an NIE"))
                    .andExpect(jsonPath("$.code").value("validation.tax-id.format"));
        }

        @Test
        @DisplayName("un cuerpo con campos no válidos da un 400 traducido con el código de la petición")
        void aBodyWithInvalidFieldsGivesATranslated400() throws Exception {
            mvc.perform(post("/test/errors/validation").header("Accept-Language", ENGLISH)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"holderName\": \"\", \"amount\": 0}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.title").value("Invalid request"))
                    .andExpect(jsonPath("$.detail").value("The request has 2 invalid field(s)"))
                    .andExpect(jsonPath("$.code").value("request.invalid-fields"));
        }

        @Test
        @DisplayName("un JSON mal formado da un 400 con el título traducido")
        void aMalformedJsonGivesA400WithATranslatedTitle() throws Exception {
            mvc.perform(post("/test/errors/validation").header("Accept-Language", ENGLISH)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{no es json"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.title").value("Invalid request"))
                    .andExpect(jsonPath("$.code").value("request.malformed"));
        }

        @Test
        @DisplayName("un cuerpo que no es JSON da un 415 traducido")
        void aBodyThatIsNotJsonGivesATranslated415() throws Exception {
            mvc.perform(post("/test/errors/validation").header("Accept-Language", ENGLISH)
                            .contentType(MediaType.TEXT_PLAIN)
                            .content("hola"))
                    .andExpect(status().isUnsupportedMediaType())
                    .andExpect(jsonPath("$.title").value("Unsupported content type"))
                    .andExpect(jsonPath("$.detail").value("Content type text/plain is not supported: send application/json"))
                    .andExpect(jsonPath("$.code").value("media-type.unsupported"));
        }
    }

    @Nested
    @DisplayName("Sin Accept-Language")
    class WithoutAcceptLanguage {

        @Test
        @DisplayName("el error sale en español, como siempre, y con su código")
        void theErrorComesInSpanishWithItsCode() throws Exception {
            mvc.perform(get("/test/errors/insufficient-deposit"))
                    .andExpect(status().isUnprocessableContent())
                    .andExpect(jsonPath("$.title").value("Regla de negocio incumplida"))
                    .andExpect(jsonPath("$.detail").value(
                            "El depósito inicial de 10.00 EUR no alcanza el mínimo exigido de 50.00 EUR"))
                    .andExpect(jsonPath("$.code").value("error.initial-deposit.insufficient"));
        }

        @Test
        @DisplayName("un error sin clave en los ficheros muestra su texto en español")
        void anErrorWithoutAKeyShowsItsSpanishText() throws Exception {
            mvc.perform(get("/test/errors/business-rule").header("Accept-Language", ENGLISH))
                    .andExpect(status().isUnprocessableContent())
                    .andExpect(jsonPath("$.title").value("Business rule violated"))
                    .andExpect(jsonPath("$.detail").value("Regla de prueba incumplida"))
                    .andExpect(jsonPath("$.code").value("test.business-rule"));
        }
    }
}
