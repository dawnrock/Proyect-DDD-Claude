package com.dawnrock.ddd.adapter.in.web;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.security.test.context.support.WithMockUser;

import com.dawnrock.ddd.application.AccountNotFoundException;
import com.dawnrock.ddd.application.Caller;

/** El enlace «Libro mayor» de la cabecera (#259): solo para el administrador, también en las páginas de error. */
@WebMvcTest({AccountListController.class, AccountDetailController.class})
class GeneralLedgerHeaderLinkTests extends AccountWebTestSupport {

    private static final String LINK = "href=\"/bank/general-ledger\"";

    private void twoAccounts() {
        when(queries.listAccounts(any(Caller.class))).thenReturn(List.of(
                ownAccount(UUID.randomUUID(), "ES1234567890123456789012", "Ada"),
                ownAccount(UUID.randomUUID(), "ES9876543210987654321098", "Ada")));
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    @DisplayName("El administrador ve el enlace «Libro mayor» en la cabecera")
    void theAdministratorSeesTheLedgerLink() throws Exception {
        twoAccounts();

        mvc.perform(get("/"))
                .andExpect(content().string(containsString(LINK)))
                .andExpect(content().string(containsString("Libro mayor")));
    }

    @ParameterizedTest(name = "{0}: {1}")
    @CsvSource({"es, Libro mayor", "en, General ledger", "ca, Llibre major", "eu, Liburu nagusia"})
    @WithMockUser(username = "admin", roles = "ADMIN")
    @DisplayName("El texto del enlace se puede ocultar a la vista en el móvil, pero sigue en la página para el lector de pantalla")
    void theLinkTextCanBeHiddenFromSightButStaysInThePage(String language, String text) throws Exception {
        twoAccounts();

        mvc.perform(get("/").header("Accept-Language", language))
                .andExpect(content().string(containsString("<span class=\"header-label\">" + text + "</span></a>")));
    }

    @Test
    @WithMockUser(username = "ada", roles = "USER")
    @DisplayName("Un cliente no ve el enlace «Libro mayor»")
    void aCustomerDoesNotSeeTheLedgerLink() throws Exception {
        twoAccounts();

        mvc.perform(get("/"))
                .andExpect(content().string(not(containsString(LINK))))
                .andExpect(content().string(not(containsString("Libro mayor"))));
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    @DisplayName("En la página 404 el administrador también ve el enlace")
    void theAdministratorSeesTheLinkOnTheNotFoundPage() throws Exception {
        when(queries.findAccount(any(Caller.class), any(UUID.class))).thenThrow(new AccountNotFoundException(ACCOUNT_ID));

        mvc.perform(get("/accounts/" + ACCOUNT_ID))
                .andExpect(status().isNotFound())
                .andExpect(content().string(containsString(LINK)));
    }

    @Test
    @WithMockUser(username = "ada", roles = "USER")
    @DisplayName("En la página 404 un cliente no ve el enlace")
    void aCustomerDoesNotSeeTheLinkOnTheNotFoundPage() throws Exception {
        when(queries.findAccount(any(Caller.class), any(UUID.class))).thenThrow(new AccountNotFoundException(ACCOUNT_ID));

        mvc.perform(get("/accounts/" + ACCOUNT_ID))
                .andExpect(status().isNotFound())
                .andExpect(content().string(not(containsString(LINK))));
    }
}
