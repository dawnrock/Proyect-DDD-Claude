package com.dawnrock.ddd.adapter.in.web;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import java.math.BigDecimal;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithAnonymousUser;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.dawnrock.ddd.adapter.in.SecuritySupport;
import com.dawnrock.ddd.adapter.in.TestUsers;
import com.dawnrock.ddd.application.Caller;
import com.dawnrock.ddd.application.CurrencyLedgerTotals;
import com.dawnrock.ddd.application.ForbiddenOperationException;
import com.dawnrock.ddd.application.GeneralLedgerQueries;
import com.dawnrock.ddd.application.GeneralLedgerSummary;
import com.dawnrock.ddd.application.LedgerTotals;

/** Pantalla del libro mayor (#259): solo para el administrador; lee el resumen del puerto, simulado aquí. */
@WebMvcTest(GeneralLedgerWebController.class)
@Import({WebFormat.class, WebSecurityConfig.class, SecuritySupport.class, TestUsers.class})
class GeneralLedgerWebControllerTests {

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private GeneralLedgerQueries ledger;

    static GeneralLedgerSummary summary() {
        CurrencyLedgerTotals eur = new CurrencyLedgerTotals("EUR", new BigDecimal("100.00"), new BigDecimal("20.00"),
                new BigDecimal("80.00"), new BigDecimal("0.00"), 2);
        CurrencyLedgerTotals gbp = new CurrencyLedgerTotals("GBP", new BigDecimal("50.00"), new BigDecimal("0.00"),
                new BigDecimal("58.00"), new BigDecimal("0.58"), 1);
        LedgerTotals total = new LedgerTotals(new BigDecimal("158.58"), new BigDecimal("158.58"),
                new BigDecimal("80.00"), new BigDecimal("58.00"), new BigDecimal("138.00"), new BigDecimal("138.00"),
                new BigDecimal("0.58"), 3);
        return new GeneralLedgerSummary("EUR", List.of(eur, gbp), total);
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    @DisplayName("El administrador ve el libro mayor con el resumen en el modelo")
    void theAdministratorSeesTheLedgerWithTheSummaryInTheModel() throws Exception {
        when(ledger.summary(any(Caller.class))).thenReturn(summary());

        mvc.perform(get("/bank/general-ledger"))
                .andExpect(status().isOk())
                .andExpect(view().name("bank/general-ledger"))
                .andExpect(model().attribute("ledger", summary()));
    }

    @Test
    @WithMockUser(username = "ada", roles = "USER")
    @DisplayName("Un cliente recibe la página 403 y el servicio no se consulta")
    void aCustomerGetsThe403PageWithoutTouchingTheService() throws Exception {
        mvc.perform(get("/bank/general-ledger"))
                .andExpect(status().isForbidden())
                .andExpect(forwardedUrl("/error/403"));

        verifyNoInteractions(ledger);
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    @DisplayName("Si el servicio rechaza al llamante, se pinta la página 403")
    void whenTheServiceRejectsTheCallerThe403PageIsShown() throws Exception {
        when(ledger.summary(any(Caller.class))).thenThrow(ForbiddenOperationException.viewGeneralLedger());

        mvc.perform(get("/bank/general-ledger"))
                .andExpect(status().isForbidden())
                .andExpect(view().name("error/403"));
    }

    @Test
    @WithAnonymousUser
    @DisplayName("Sin sesión se redirige al inicio de sesión")
    void withoutASessionTheUserIsRedirectedToLogin() throws Exception {
        mvc.perform(get("/bank/general-ledger"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));

        verifyNoInteractions(ledger);
    }
}
