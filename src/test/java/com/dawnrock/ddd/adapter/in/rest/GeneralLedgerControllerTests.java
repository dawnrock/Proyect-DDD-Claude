package com.dawnrock.ddd.adapter.in.rest;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithAnonymousUser;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.dawnrock.ddd.adapter.in.SecuritySupport;
import com.dawnrock.ddd.adapter.in.TestUsers;
import com.dawnrock.ddd.application.Caller;
import com.dawnrock.ddd.application.CurrencyLedgerTotals;
import com.dawnrock.ddd.application.ForbiddenOperationException;
import com.dawnrock.ddd.application.GeneralLedgerCommands;
import com.dawnrock.ddd.application.GeneralLedgerQueries;
import com.dawnrock.ddd.application.GeneralLedgerSummary;
import com.dawnrock.ddd.application.LedgerTotals;

@WithMockUser(username = "admin", roles = "ADMIN")
@WebMvcTest(GeneralLedgerController.class)
@Import({ApiSecurityConfig.class, SecuritySupport.class, TestUsers.class})
@DisplayName("Libro mayor: GET /api/bank/general-ledger")
class GeneralLedgerControllerTests {

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private GeneralLedgerQueries ledger;

    @MockitoBean
    private GeneralLedgerCommands commands;

    private static GeneralLedgerSummary summary(String accountBalances) {
        return new GeneralLedgerSummary("EUR", List.of(
                new CurrencyLedgerTotals("EUR", new BigDecimal("166.42"), new BigDecimal("0.00"),
                        new BigDecimal("166.42"), new BigDecimal("0.00"), 2),
                new CurrencyLedgerTotals("GBP", new BigDecimal("100.00"), new BigDecimal("0.00"),
                        new BigDecimal("117.00"), new BigDecimal("0.58"), 1)),
                new LedgerTotals(new BigDecimal("283.42"), new BigDecimal("283.42"), new BigDecimal("50.00"),
                        new BigDecimal("117.00"), new BigDecimal("166.42"), new BigDecimal(accountBalances),
                        new BigDecimal("0.58"), new BigDecimal("10.00"), new BigDecimal("1000.00"), 3));
    }

    @Test
    @DisplayName("El administrador recibe 200 con las filas por divisa, los totales y reconciled")
    void theAdministratorGets200WithTheTotals() throws Exception {
        given(ledger.summary(any(Caller.class))).willReturn(summary("166.42"));

        mvc.perform(get("/api/bank/general-ledger"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.ledgerCurrency").value("EUR"))
                .andExpect(jsonPath("$.currencies.length()").value(2))
                .andExpect(jsonPath("$.currencies[1].currency").value("GBP"))
                .andExpect(jsonPath("$.currencies[1].amountIn").value(100.00))
                .andExpect(jsonPath("$.currencies[1].amountOut").value(0.00))
                .andExpect(jsonPath("$.currencies[1].ledgerValue").value(117.00))
                .andExpect(jsonPath("$.currencies[1].marginEarned").value(0.58))
                .andExpect(jsonPath("$.currencies[1].operations").value(1))
                .andExpect(jsonPath("$.total.debits").value(283.42))
                .andExpect(jsonPath("$.total.credits").value(283.42))
                .andExpect(jsonPath("$.total.cash").value(50.00))
                .andExpect(jsonPath("$.total.foreignCurrencyPosition").value(117.00))
                .andExpect(jsonPath("$.total.customerDeposits").value(166.42))
                .andExpect(jsonPath("$.total.accountBalances").value(166.42))
                .andExpect(jsonPath("$.total.fxIncome").value(0.58))
                .andExpect(jsonPath("$.total.operatingExpenses").value(10.00))
                .andExpect(jsonPath("$.total.bankEquity").value(1000.00))
                .andExpect(jsonPath("$.total.entries").value(3))
                .andExpect(jsonPath("$.total.reconciled").value(true));

        verify(ledger).summary(Caller.administrator("admin"));
    }

    @Test
    @DisplayName("Si los depósitos de clientes y los saldos no coinciden, reconciled es false")
    void reconciledIsFalseWhenTheFiguresDoNotMatch() throws Exception {
        given(ledger.summary(any(Caller.class))).willReturn(summary("100.00"));

        mvc.perform(get("/api/bank/general-ledger"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total.reconciled").value(false));
    }

    @Test
    @DisplayName("Un libro sin asientos responde 200 con la lista de divisas vacía")
    void anEmptyLedgerRespondsWithNoCurrencies() throws Exception {
        given(ledger.summary(any(Caller.class))).willReturn(new GeneralLedgerSummary("EUR", List.of(),
                new LedgerTotals(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                        BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, 0)));

        mvc.perform(get("/api/bank/general-ledger"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.currencies.length()").value(0))
                .andExpect(jsonPath("$.total.entries").value(0))
                .andExpect(jsonPath("$.total.reconciled").value(true));
    }

    @Test
    @WithMockUser(username = "ada", roles = "USER")
    @DisplayName("Un cliente recibe 403 con el código del libro mayor y no llama al servicio")
    void aCustomerGets403WithTheGeneralLedgerCode() throws Exception {
        mvc.perform(get("/api/bank/general-ledger"))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.code").value("error.forbidden.general-ledger"));

        verifyNoInteractions(ledger);
    }

    @Test
    @WithAnonymousUser
    @DisplayName("Sin credenciales responde 401 No autenticado y no llama al servicio")
    void withoutCredentialsRespondsWith401() throws Exception {
        mvc.perform(get("/api/bank/general-ledger"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.title").value("No autenticado"));

        verifyNoInteractions(ledger);
    }

    @Test
    @DisplayName("Si el servicio lanza ForbiddenOperationException la respuesta es 403")
    void whenTheServiceThrowsForbiddenOperationExceptionTheResponseIs403() throws Exception {
        given(ledger.summary(any(Caller.class))).willThrow(ForbiddenOperationException.viewGeneralLedger());

        mvc.perform(get("/api/bank/general-ledger"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("error.forbidden.general-ledger"));
    }
}
