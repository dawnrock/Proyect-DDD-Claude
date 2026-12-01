package com.dawnrock.ddd.adapter.in.rest;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.dawnrock.ddd.adapter.in.SecuritySupport;
import com.dawnrock.ddd.adapter.in.TestUsers;
import com.dawnrock.ddd.application.MoneyMovementCommands;

/**
 * Los errores de la cadena de seguridad de la API y la validación de los cuerpos en el idioma de
 * {@code Accept-Language} (#224, ADR 0029), con su {@code code}. En español no cambian (los fijan
 * {@link ApiSecurityTests} y los tests de cada controlador).
 */
@WebMvcTest(TransferController.class)
@Import({ApiSecurityConfig.class, SecuritySupport.class, TestUsers.class})
class ApiErrorsInEnglishTests {

    private static final String ENGLISH = "en";

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private MoneyMovementCommands movements;

    @Test
    @DisplayName("Sin token, el 401 sale en inglés y con su código")
    void withoutATokenThe401IsInEnglish() throws Exception {
        mvc.perform(get("/api/accounts").header("Accept-Language", ENGLISH))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.title").value("Not authenticated"))
                .andExpect(jsonPath("$.detail").value(
                        "You must authenticate to use the API: request a token at POST /api/auth/token and send it as Bearer"))
                .andExpect(jsonPath("$.code").value("auth.unauthenticated"));
    }

    @Test
    @DisplayName("Con un token no válido, el 401 sale en inglés y con su código")
    void withAnInvalidTokenThe401IsInEnglish() throws Exception {
        mvc.perform(get("/api/accounts").header("Accept-Language", ENGLISH)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer no-es-un-jwt"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("The token is invalid or has expired"))
                .andExpect(jsonPath("$.code").value("auth.invalid-token"));
    }

    @Test
    @WithMockUser(username = "ada")
    @DisplayName("Un cliente que abre cuentas recibe el 403 en inglés con el código de la operación")
    void aCustomerOpeningAccountsGetsThe403InEnglish() throws Exception {
        mvc.perform(post("/api/accounts").header("Accept-Language", ENGLISH)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.title").value("Access denied"))
                .andExpect(jsonPath("$.detail").value("Only an administrator can open accounts"))
                .andExpect(jsonPath("$.code").value("error.forbidden.open-accounts"));
    }

    @Test
    @WithMockUser(username = "ada")
    @DisplayName("Sin cabecera, el 403 sale en español, como siempre")
    void withoutTheHeaderThe403IsInSpanish() throws Exception {
        mvc.perform(post("/api/accounts").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.title").value("Acceso denegado"))
                .andExpect(jsonPath("$.detail").value("Solo un administrador puede abrir cuentas"));
    }

    @Test
    @WithMockUser(username = "ada")
    @DisplayName("Un cuerpo con campos no válidos da los mensajes de cada campo en inglés")
    void aBodyWithInvalidFieldsGivesEachFieldMessageInEnglish() throws Exception {
        mvc.perform(post("/api/transfers").header("Accept-Language", ENGLISH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetAccountNumber\": \"FR76\", \"amount\": 0, \"currency\": \"eur\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.sourceAccountId").value("The source account is required"))
                .andExpect(jsonPath("$.errors.targetAccountNumber")
                        .value("The target account number must be a Spanish IBAN: ES and 22 digits"))
                .andExpect(jsonPath("$.errors.amount").value("The amount must be positive"))
                .andExpect(jsonPath("$.errors.currency").value("The currency must be a three-letter upper-case ISO 4217 code"));
    }
}
