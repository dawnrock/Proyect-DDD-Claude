package com.dawnrock.ddd.adapter.in.rest;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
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
import com.dawnrock.ddd.application.CurrencyRevaluation;
import com.dawnrock.ddd.application.RevaluationCommands;
import com.dawnrock.ddd.application.RevaluationResult;
import com.dawnrock.ddd.domain.model.ExchangeRateUnavailableException;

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

    @MockitoBean
    private RevaluationCommands revaluations;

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

    @Test
    @DisplayName("Una divisa revalorizada lleva su revalorización acumulada, el último tipo y su fecha; sin revalorizar, no los lleva")
    void aRevaluedCurrencyCarriesItsRevaluationAndLastRate() throws Exception {
        given(ledger.summary(any(Caller.class))).willReturn(new GeneralLedgerSummary("EUR", List.of(
                new CurrencyLedgerTotals("EUR", new BigDecimal("166.42"), new BigDecimal("0.00"),
                        new BigDecimal("166.42"), new BigDecimal("0.00"), 2),
                new CurrencyLedgerTotals("GBP", new BigDecimal("100.00"), new BigDecimal("0.00"),
                        new BigDecimal("119.00"), new BigDecimal("0.58"), 2, new BigDecimal("2.00"),
                        Optional.of(new BigDecimal("1.19")), Optional.of(LocalDate.of(2026, 12, 7)))),
                new LedgerTotals(new BigDecimal("283.42"), new BigDecimal("283.42"), new BigDecimal("50.00"),
                        new BigDecimal("119.00"), new BigDecimal("166.42"), new BigDecimal("166.42"),
                        new BigDecimal("0.58"), new BigDecimal("0.00"), new BigDecimal("0.00"),
                        new BigDecimal("2.00"), new BigDecimal("1.50"), 4)));

        mvc.perform(get("/api/bank/general-ledger"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.currencies[0].revaluation").value(0))
                .andExpect(jsonPath("$.currencies[0].lastRevaluationRate").doesNotExist())
                .andExpect(jsonPath("$.currencies[0].lastRevaluationDate").doesNotExist())
                .andExpect(jsonPath("$.currencies[1].revaluation").value(2.00))
                .andExpect(jsonPath("$.currencies[1].lastRevaluationRate").value(1.19))
                .andExpect(jsonPath("$.currencies[1].lastRevaluationDate").value("2026-12-07"))
                .andExpect(jsonPath("$.total.unrealizedFxGains").value(2.00))
                .andExpect(jsonPath("$.total.unrealizedFxLosses").value(1.50));
    }

    @Nested
    @DisplayName("POST /api/bank/general-ledger/revaluations")
    class Revaluations {

        private static final String PATH = "/api/bank/general-ledger/revaluations";

        @Test
        @DisplayName("El administrador recibe 200 con una fila por divisa y su estado; el tipo y su fecha se omiten sin tipo")
        void theAdministratorGets200WithTheStatuses() throws Exception {
            given(revaluations.revalue(any(Caller.class))).willReturn(new RevaluationResult(List.of(
                    new CurrencyRevaluation("GBP", Optional.of(new BigDecimal("1.19")),
                            Optional.of(LocalDate.of(2026, 12, 7)), new BigDecimal("2.00"), CurrencyRevaluation.BOOKED),
                    new CurrencyRevaluation("USD", Optional.empty(), Optional.empty(), new BigDecimal("0.00"),
                            CurrencyRevaluation.NO_RATE))));

            mvc.perform(post(PATH))
                    .andExpect(status().isOk())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                    .andExpect(jsonPath("$.currencies.length()").value(2))
                    .andExpect(jsonPath("$.currencies[0].currency").value("GBP"))
                    .andExpect(jsonPath("$.currencies[0].rate").value(1.19))
                    .andExpect(jsonPath("$.currencies[0].rateDate").value("2026-12-07"))
                    .andExpect(jsonPath("$.currencies[0].difference").value(2.00))
                    .andExpect(jsonPath("$.currencies[0].status").value("BOOKED"))
                    .andExpect(jsonPath("$.currencies[1].currency").value("USD"))
                    .andExpect(jsonPath("$.currencies[1].rate").doesNotExist())
                    .andExpect(jsonPath("$.currencies[1].rateDate").doesNotExist())
                    .andExpect(jsonPath("$.currencies[1].difference").value(0.00))
                    .andExpect(jsonPath("$.currencies[1].status").value("NO_RATE"));

            verify(revaluations).revalue(Caller.administrator("admin"));
        }

        @Test
        @DisplayName("Sin posición en divisa responde 200 con la lista vacía")
        void withoutAPositionItRespondsWithNoCurrencies() throws Exception {
            given(revaluations.revalue(any(Caller.class))).willReturn(new RevaluationResult(List.of()));

            mvc.perform(post(PATH))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.currencies.length()").value(0));
        }

        @Test
        @DisplayName("Con el proveedor de tipos caído responde 503 Servicio no disponible, sin Retry-After")
        void withTheProviderDownResponds503() throws Exception {
            given(revaluations.revalue(any(Caller.class)))
                    .willThrow(new ExchangeRateUnavailableException("tiempo de espera agotado", null));

            mvc.perform(post(PATH))
                    .andExpect(status().isServiceUnavailable())
                    .andExpect(header().doesNotExist("Retry-After"))
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                    .andExpect(jsonPath("$.code").value("error.exchange-rate.unavailable"));
        }

        @Test
        @WithMockUser(username = "ada", roles = "USER")
        @DisplayName("Un cliente recibe 403 con el código de la revalorización y no llama al servicio")
        void aCustomerGets403() throws Exception {
            mvc.perform(post(PATH))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.status").value(403));

            verifyNoInteractions(revaluations);
        }

        @Test
        @DisplayName("Si el servicio lanza ForbiddenOperationException la respuesta es 403 con el código de la revalorización")
        void whenTheServiceThrowsForbiddenTheResponseIs403() throws Exception {
            given(revaluations.revalue(any(Caller.class))).willThrow(ForbiddenOperationException.revalue());

            mvc.perform(post(PATH))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("error.forbidden.revaluation"));
        }

        @Test
        @WithAnonymousUser
        @DisplayName("Sin credenciales responde 401 y no llama al servicio")
        void withoutCredentialsRespondsWith401() throws Exception {
            mvc.perform(post(PATH))
                    .andExpect(status().isUnauthorized());

            verifyNoInteractions(revaluations);
        }
    }
}
