package com.dawnrock.ddd.adapter.in.rest;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.dawnrock.ddd.adapter.in.SecuritySupport;
import com.dawnrock.ddd.adapter.in.TestUsers;
import com.dawnrock.ddd.application.AccountOpeningCommands;
import com.dawnrock.ddd.application.CheckingAccountQueries;
import com.dawnrock.ddd.application.MoneyMovementCommands;

/** Los fallos imprevistos de la API (#282): dentro de un controlador y antes de llegar a él, en la cadena de seguridad. */
@WebMvcTest(AccountController.class)
@Import({ApiSecurityConfig.class, SecuritySupport.class, TestUsers.class})
class ApiUnexpectedErrorsTests {

    private static final String SECRET = "detalle interno que nadie debe ver";

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private CheckingAccountQueries queries;

    @MockitoBean
    private AccountOpeningCommands commands;

    @MockitoBean
    private MoneyMovementCommands movements;

    @MockitoBean(name = "jwtDecoder")
    private JwtDecoder decoder;

    private static void isOurUnexpectedError(ResultActions response) throws Exception {
        response.andExpect(status().isInternalServerError())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.title").value("Error inesperado"))
                .andExpect(jsonPath("$.code").value("server.unexpected"))
                .andExpect(content().string(not(containsString(SECRET))))
                .andExpect(header().exists("Content-Security-Policy"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"));
    }

    @Test
    @WithMockUser(username = "ada")
    @DisplayName("Si falla el caso de uso, el 500 es un ProblemDetail y conserva las cabeceras de seguridad")
    void aFailingUseCaseGivesAProblemDetailWithTheSecurityHeaders() throws Exception {
        when(queries.listAccounts(any())).thenThrow(new IllegalStateException(SECRET));

        isOurUnexpectedError(mvc.perform(get("/api/accounts")));
    }

    @Test
    @DisplayName("Si falla la comprobación del token, antes de llegar al controlador, la respuesta es la misma")
    void aFailureWhileCheckingTheTokenGivesTheSameAnswer() throws Exception {
        when(decoder.decode(anyString())).thenThrow(new IllegalStateException(SECRET));

        isOurUnexpectedError(mvc.perform(get("/api/accounts")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenOfThisApi())));
    }

    /** Un token con el emisor de la API: basta para que la cadena elija su decodificador, que aquí es el simulado. */
    private static String tokenOfThisApi() {
        return base64("{\"alg\":\"HS256\"}") + "." + base64("{\"iss\":\"ddd-lab\"}") + "." + base64("firma");
    }

    private static String base64(String text) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(text.getBytes(StandardCharsets.UTF_8));
    }
}
