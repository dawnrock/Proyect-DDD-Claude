package com.dawnrock.ddd.adapter.in.web;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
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

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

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
import com.dawnrock.ddd.application.CurrencyRevaluation;
import com.dawnrock.ddd.application.ForbiddenOperationException;
import com.dawnrock.ddd.application.RevaluationCommands;
import com.dawnrock.ddd.application.RevaluationResult;
import com.dawnrock.ddd.domain.model.ExchangeRateUnavailableException;

/** «Revalorizar ahora» desde la web (#261): un aviso por cada resultado y Post/Redirect/Get, con el puerto simulado. */
@WebMvcTest(RevaluationWebController.class)
@Import({WebFormat.class, WebSecurityConfig.class, SecuritySupport.class, TestUsers.class})
class RevaluationWebControllerTests {

    private static final String REVALUATIONS = "/bank/general-ledger/revaluations";

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private RevaluationCommands commands;

    private static CurrencyRevaluation row(String currency, String status, String difference) {
        boolean noRate = CurrencyRevaluation.NO_RATE.equals(status);
        return new CurrencyRevaluation(currency, noRate ? Optional.empty() : Optional.of(new BigDecimal("1.19")),
                noRate ? Optional.empty() : Optional.of(LocalDate.of(2026, 12, 7)), new BigDecimal(difference), status);
    }

    private void revaluationReturns(CurrencyRevaluation... rows) {
        when(commands.revalue(any(Caller.class))).thenReturn(new RevaluationResult(List.of(rows)));
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    @DisplayName("Revalorizar con diferencias avisa de cuántas divisas se han revalorizado")
    void revaluingWithDifferencesSaysHowManyCurrenciesWereRevalued() throws Exception {
        revaluationReturns(row("GBP", CurrencyRevaluation.BOOKED, "2.00"), row("USD", CurrencyRevaluation.BOOKED, "-1.00"),
                row("CHF", CurrencyRevaluation.UNCHANGED, "0.00"));

        mvc.perform(post(REVALUATIONS).with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/bank/general-ledger"))
                .andExpect(flash().attribute("message", containsString("2")))
                .andExpect(flash().attributeCount(1));

        verify(commands).revalue(Caller.administrator("admin"));
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    @DisplayName("Sin posición en divisa avisa de que no hay nada que revalorizar")
    void withoutAForeignPositionItSaysThereIsNothingToRevalue() throws Exception {
        revaluationReturns();

        mvc.perform(post(REVALUATIONS).with(csrf()))
                .andExpect(redirectedUrl("/bank/general-ledger"))
                .andExpect(flash().attribute("message", containsString("posición en divisa")))
                .andExpect(flash().attributeCount(1));
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    @DisplayName("Si ninguna diferencia cambia, avisa de que no hay cambios")
    void withoutDifferencesItSaysNothingChanged() throws Exception {
        revaluationReturns(row("GBP", CurrencyRevaluation.UNCHANGED, "0.00"),
                row("USD", CurrencyRevaluation.ALREADY_REVALUED, "0.00"));

        mvc.perform(post(REVALUATIONS).with(csrf()))
                .andExpect(redirectedUrl("/bank/general-ledger"))
                .andExpect(flash().attribute("message", containsString("Sin cambios")))
                .andExpect(flash().attributeCount(1));
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    @DisplayName("Las divisas sin tipo se avisan aparte, con las que sí se revalorizaron")
    void currenciesWithoutARateAreReportedSeparately() throws Exception {
        revaluationReturns(row("GBP", CurrencyRevaluation.BOOKED, "2.00"), row("JPY", CurrencyRevaluation.NO_RATE, "0.00"),
                row("XAU", CurrencyRevaluation.NO_RATE, "0.00"));

        mvc.perform(post(REVALUATIONS).with(csrf()))
                .andExpect(redirectedUrl("/bank/general-ledger"))
                .andExpect(flash().attribute("message", containsString("1")))
                .andExpect(flash().attribute("noRate", containsString("JPY, XAU")))
                .andExpect(flash().attribute("noRate", not(containsString("GBP"))));
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    @DisplayName("Si todas las divisas carecen de tipo, avisa de ellas y no dice que no hay cambios")
    void whenEveryCurrencyLacksARateOnlyThatNoticeIsShown() throws Exception {
        revaluationReturns(row("JPY", CurrencyRevaluation.NO_RATE, "0.00"));

        mvc.perform(post(REVALUATIONS).with(csrf()))
                .andExpect(flash().attribute("noRate", containsString("JPY")))
                .andExpect(flash().attributeCount(1));
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    @DisplayName("Si el proveedor de tipos no responde, vuelve al libro con el mensaje como error")
    void whenTheProviderIsDownTheMessageIsAnErrorNotice() throws Exception {
        when(commands.revalue(any(Caller.class))).thenThrow(new ExchangeRateUnavailableException("sin red", null));

        mvc.perform(post(REVALUATIONS).with(csrf()))
                .andExpect(redirectedUrl("/bank/general-ledger"))
                .andExpect(flash().attribute("rejection", containsString("tipos de cambio no está disponible")))
                .andExpect(flash().attributeCount(1));
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    @DisplayName("Si el servicio rechaza al llamante, se pinta la página 403")
    void whenTheServiceRejectsTheCallerThe403PageIsShown() throws Exception {
        when(commands.revalue(any(Caller.class))).thenThrow(ForbiddenOperationException.revalue());

        mvc.perform(post(REVALUATIONS).with(csrf()))
                .andExpect(status().isForbidden())
                .andExpect(view().name("error/403"));
    }

    @Test
    @WithMockUser(username = "ada", roles = "USER")
    @DisplayName("Un cliente recibe la página 403 y el servicio no se llama")
    void aCustomerGetsThe403PageWithoutTouchingTheService() throws Exception {
        mvc.perform(post(REVALUATIONS).with(csrf()))
                .andExpect(status().isForbidden())
                .andExpect(forwardedUrl("/error/403"));

        verifyNoInteractions(commands);
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    @DisplayName("Sin token CSRF no se revaloriza")
    void withoutACsrfTokenNothingIsRevalued() throws Exception {
        mvc.perform(post(REVALUATIONS)).andExpect(status().isForbidden());

        verifyNoInteractions(commands);
    }
}
