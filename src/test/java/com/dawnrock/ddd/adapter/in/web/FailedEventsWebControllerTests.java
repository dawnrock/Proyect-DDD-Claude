package com.dawnrock.ddd.adapter.in.web;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.dawnrock.ddd.adapter.in.SecuritySupport;
import com.dawnrock.ddd.adapter.in.TestUsers;
import com.dawnrock.ddd.application.Caller;
import com.dawnrock.ddd.application.FailedEventCommands;
import com.dawnrock.ddd.application.ForbiddenOperationException;

/** «Reintentar todos» los eventos sin entregar desde la web (#298), con el puerto simulado. */
@WebMvcTest(FailedEventsWebController.class)
@Import({WebFormat.class, WebSecurityConfig.class, SecuritySupport.class, TestUsers.class})
class FailedEventsWebControllerTests {

    private static final String RETRY = "/bank/general-ledger/failed-events/retry";

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private FailedEventCommands commands;

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    @DisplayName("Reintentar vuelve al libro mayor y avisa de cuántos eventos se volverán a entregar")
    void retryingGoesBackToTheLedgerAndSaysHowMany() throws Exception {
        when(commands.retryFailedEvents(any(Caller.class))).thenReturn(3);

        mvc.perform(post(RETRY).with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/bank/general-ledger"))
                .andExpect(flash().attribute("message", "Eventos que se volverán a entregar en unos segundos: 3"));

        verify(commands).retryFailedEvents(Caller.administrator("admin"));
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    @DisplayName("Si ya no quedaba ninguno sin entregar, lo dice")
    void whenNothingWasLeftItSaysSo() throws Exception {
        mvc.perform(post(RETRY).with(csrf()))
                .andExpect(redirectedUrl("/bank/general-ledger"))
                .andExpect(flash().attribute("message", "No había eventos sin entregar"));
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    @DisplayName("Si el servicio rechaza al llamante, se pinta la página 403")
    void whenTheServiceRejectsTheCallerThe403PageIsShown() throws Exception {
        when(commands.retryFailedEvents(any(Caller.class))).thenThrow(ForbiddenOperationException.manageFailedEvents());

        mvc.perform(post(RETRY).with(csrf()))
                .andExpect(status().isForbidden())
                .andExpect(view().name("error/403"));
    }

    @Test
    @WithMockUser(username = "ada", roles = "USER")
    @DisplayName("Un cliente recibe la página 403 y no se reintenta nada")
    void aCustomerGetsThe403PageAndNothingIsRetried() throws Exception {
        mvc.perform(post(RETRY).with(csrf()))
                .andExpect(status().isForbidden())
                .andExpect(forwardedUrl("/error/403"));

        verifyNoInteractions(commands);
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    @DisplayName("Sin token CSRF no se reintenta nada")
    void withoutACsrfTokenNothingIsRetried() throws Exception {
        mvc.perform(post(RETRY)).andExpect(status().isForbidden());

        verifyNoInteractions(commands);
    }
}
