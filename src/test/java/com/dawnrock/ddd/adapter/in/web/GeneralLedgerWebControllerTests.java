package com.dawnrock.ddd.adapter.in.web;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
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
@Import({WebFormat.class, WebSecurityConfig.class, SecuritySupport.class, TestUsers.class, GeneralLedgerPage.class})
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
                new BigDecimal("0.58"), BigDecimal.ZERO, BigDecimal.ZERO, 3);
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

    private static GeneralLedgerSummary summaryWith(BigDecimal customerDeposits, BigDecimal accountBalances) {
        GeneralLedgerSummary base = summary();
        LedgerTotals t = base.total();
        return new GeneralLedgerSummary("EUR", base.currencies(), new LedgerTotals(t.debits(), t.credits(), t.cash(),
                t.foreignCurrencyPosition(), customerDeposits, accountBalances, t.fxIncome(),
                t.operatingExpenses(), t.bankEquity(), t.entries()));
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    @DisplayName("La página muestra la fila de la libra y los totales, con los importes en el idioma elegido")
    void thePageShowsTheGbpRowAndTheTotals() throws Exception {
        when(ledger.summary(any(Caller.class))).thenReturn(summary());

        mvc.perform(get("/bank/general-ledger"))
                .andExpect(content().string(containsString("<h1 class=\"h3 mb-3\">Libro mayor</h1>")))
                .andExpect(content().string(containsString("<caption")))
                .andExpect(content().string(containsString("scope=\"col\"")))
                .andExpect(content().string(containsString("scope=\"row\"")))
                .andExpect(content().string(containsString(">GBP<")))
                .andExpect(content().string(containsString("50,00 GBP")))
                .andExpect(content().string(containsString("58,00 €")))
                .andExpect(content().string(containsString("0,58 €")))
                .andExpect(content().string(containsString("Valor en EUR")))
                .andExpect(content().string(containsString("Debe 158,58 € · Haber 158,58 €")))
                .andExpect(content().string(containsString("Depósitos de clientes")))
                .andExpect(content().string(containsString("138,00 €")))
                .andExpect(content().string(not(containsString("Pendiente de conciliar"))))
                .andExpect(content().string(not(containsString("No hay asientos"))));
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    @DisplayName("En inglés, el libro mayor sale en inglés y con los importes británicos")
    void inEnglishTheLedgerComesInEnglish() throws Exception {
        when(ledger.summary(any(Caller.class))).thenReturn(summary());

        mvc.perform(get("/bank/general-ledger").header("Accept-Language", "en"))
                .andExpect(content().string(containsString(">General ledger</h1>")))
                .andExpect(content().string(containsString("Margin earned")))
                .andExpect(content().string(containsString("£50.00")))
                .andExpect(content().string(containsString("€0.58")))
                .andExpect(content().string(not(containsString("Libro mayor"))));
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    @DisplayName("Si los depósitos no cuadran con los saldos de las cuentas, marca «Pendiente de conciliar»")
    void whenTheyDoNotMatchItShowsPendingReconciliation() throws Exception {
        when(ledger.summary(any(Caller.class)))
                .thenReturn(summaryWith(new BigDecimal("138.00"), new BigDecimal("140.00")));

        mvc.perform(get("/bank/general-ledger"))
                .andExpect(content().string(containsString("Pendiente de conciliar")))
                .andExpect(content().string(containsString("140,00 €")));
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    @DisplayName("Sin asientos, muestra el mensaje de libro vacío en lugar de la tabla")
    void withoutEntriesItShowsTheEmptyState() throws Exception {
        BigDecimal zero = new BigDecimal("0.00");
        when(ledger.summary(any(Caller.class))).thenReturn(new GeneralLedgerSummary("EUR", List.of(),
                new LedgerTotals(zero, zero, zero, zero, zero, zero, zero, zero, zero, 0)));

        mvc.perform(get("/bank/general-ledger"))
                .andExpect(content().string(containsString("Todavía no hay asientos en el libro mayor.")))
                .andExpect(content().string(not(containsString("<table"))));
    }
}
