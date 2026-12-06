package com.dawnrock.ddd.adapter.in.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.startsWith;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Currency;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithAnonymousUser;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.dawnrock.ddd.adapter.in.SecuritySupport;
import com.dawnrock.ddd.adapter.in.TestUsers;
import com.dawnrock.ddd.application.AccountNotFoundException;
import com.dawnrock.ddd.application.Caller;
import com.dawnrock.ddd.application.CurrencyQuoteSummary;
import com.dawnrock.ddd.application.ForeignCurrencyDepositCommands;
import com.dawnrock.ddd.application.QuoteDepositCommand;
import com.dawnrock.ddd.domain.model.ExchangeRateUnavailableException;
import com.dawnrock.ddd.domain.model.UnsupportedCurrencyPairException;

@WithMockUser(username = "admin", roles = "ADMIN")
@WebMvcTest(CurrencyQuoteController.class)
@Import({ApiSecurityConfig.class, SecuritySupport.class, TestUsers.class})
@DisplayName("Ingreso en otra divisa: /api/accounts/{id}/currency-quotes y /converted-deposits")
class CurrencyQuoteControllerTests {

    private static final UUID ACCOUNT = UUID.fromString("11111111-2222-3333-4444-555555555555");
    private static final UUID QUOTE = UUID.fromString("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee");
    private static final Instant QUOTED_AT = Instant.parse("2026-12-06T10:00:00Z");

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private ForeignCurrencyDepositCommands foreignDeposits;

    private static CurrencyQuoteSummary quote() {
        return new CurrencyQuoteSummary(QUOTE, ACCOUNT, new BigDecimal("100.00"), "GBP", new BigDecimal("116.42"),
                "EUR", new BigDecimal("1.17"), new BigDecimal("0.005"), new BigDecimal("1.16415000"),
                LocalDate.of(2026, 12, 4), QUOTED_AT, QUOTED_AT.plusSeconds(30));
    }

    @Nested
    @DisplayName("POST /api/accounts/{id}/currency-quotes")
    class Quote {

        private static final String BODY = "{\"amount\": 100.00, \"currency\": \"GBP\"}";

        private ResultActions quoteWith(String body) throws Exception {
            return mvc.perform(post("/api/accounts/{id}/currency-quotes", ACCOUNT)
                    .contentType(MediaType.APPLICATION_JSON).content(body));
        }

        @Test
        @WithAnonymousUser
        @DisplayName("Sin credenciales responde 401 No autenticado y no llama al servicio")
        void withoutCredentialsResponds401AndDoesNotCallTheService() throws Exception {
            quoteWith(BODY).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.title").value("No autenticado"));

            verifyNoInteractions(foreignDeposits);
        }

        @Test
        @DisplayName("Una petición válida responde 201 con la cotización, en orden, y sin Location")
        void aValidRequestResponds201WithTheQuoteAndNoLocation() throws Exception {
            given(foreignDeposits.quote(any(Caller.class), any())).willReturn(quote());

            quoteWith(BODY)
                    .andExpect(status().isCreated())
                    .andExpect(header().doesNotExist("Location"))
                    .andExpect(jsonPath("$.id").value(QUOTE.toString()))
                    .andExpect(jsonPath("$.accountId").value(ACCOUNT.toString()))
                    .andExpect(jsonPath("$.originalAmount").value(100.00))
                    .andExpect(jsonPath("$.originalCurrency").value("GBP"))
                    .andExpect(jsonPath("$.convertedAmount").value(116.42))
                    .andExpect(jsonPath("$.accountCurrency").value("EUR"))
                    .andExpect(jsonPath("$.marketRate").value(1.17))
                    .andExpect(jsonPath("$.margin").value(0.005))
                    .andExpect(jsonPath("$.appliedRate").value(1.16415))
                    .andExpect(jsonPath("$.rateDate").value("2026-12-04"))
                    .andExpect(jsonPath("$.quotedAt").value("2026-12-06T10:00:00Z"))
                    .andExpect(jsonPath("$.expiresAt").value("2026-12-06T10:00:30Z"))
                    .andExpect(content().string(startsWith("{\"id\":\"" + QUOTE + "\",\"accountId\"")));

            ArgumentCaptor<QuoteDepositCommand> captor = ArgumentCaptor.forClass(QuoteDepositCommand.class);
            verify(foreignDeposits).quote(any(Caller.class), captor.capture());
            assertThat(captor.getValue().accountId()).isEqualTo(ACCOUNT);
            assertThat(captor.getValue().amount()).isEqualByComparingTo("100.00");
            assertThat(captor.getValue().currency()).isEqualTo("GBP");
        }

        @Test
        @WithMockUser(username = "ada", roles = "USER")
        @DisplayName("Un usuario puede cotizar: el servicio recibe su Caller de usuario")
        void aUserCanQuoteWithTheirCaller() throws Exception {
            given(foreignDeposits.quote(any(Caller.class), any())).willReturn(quote());

            quoteWith(BODY).andExpect(status().isCreated());

            verify(foreignDeposits).quote(eq(Caller.customer("ada")), any());
        }

        @ParameterizedTest(name = "importe {0}")
        @DisplayName("Un importe que redondea a cero, negativo o por encima del máximo responde 400 con el error del campo")
        @ValueSource(strings = {"0.004", "0", "-5", "1000000000.00", "1.7976931348623155E+308"})
        void anAmountOutOfBoundsResponds400WithTheFieldError(String amount) throws Exception {
            quoteWith("{\"amount\": " + amount + ", \"currency\": \"GBP\"}")
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.title").value("Petición no válida"))
                    .andExpect(jsonPath("$.errors.amount").exists());

            verifyNoInteractions(foreignDeposits);
        }

        @ParameterizedTest(name = "cuerpo {0}")
        @DisplayName("Sin importe, sin divisa o con la divisa mal formada responde 400 con los errores de campo")
        @ValueSource(strings = {
                "{\"currency\": \"GBP\"}",
                "{\"amount\": 10}",
                "{\"amount\": 10, \"currency\": \"gbp\"}",
                "{\"amount\": 10, \"currency\": \"GBPX\"}",
                "{\"amount\": 10, \"currency\": \"\"}"})
        void aMissingAmountOrCurrencyOrAMalformedOneResponds400(String body) throws Exception {
            quoteWith(body)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.title").value("Petición no válida"))
                    .andExpect(jsonPath("$.errors").isMap());

            verifyNoInteractions(foreignDeposits);
        }

        @Test
        @DisplayName("Una divisa con formato válido pero que no es ISO 4217 responde 400 con su código")
        void anUnknownIsoCurrencyResponds400WithItsCode() throws Exception {
            quoteWith("{\"amount\": 10, \"currency\": \"XYZ\"}")
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.title").value("Petición no válida"))
                    .andExpect(jsonPath("$.code").value("error.currency.invalid"));

            verifyNoInteractions(foreignDeposits);
        }

        @Test
        @DisplayName("Un cuerpo que no es JSON responde 415 sin llamar al servicio")
        void aBodyThatIsNotJsonResponds415() throws Exception {
            mvc.perform(post("/api/accounts/{id}/currency-quotes", ACCOUNT).contentType(MediaType.TEXT_PLAIN)
                            .content("amount=1"))
                    .andExpect(status().isUnsupportedMediaType());

            verifyNoInteractions(foreignDeposits);
        }

        @Test
        @WithMockUser(username = "ada", roles = "USER")
        @DisplayName("Una cuenta ajena o desconocida responde 404 Recurso inexistente")
        void aForeignOrUnknownAccountResponds404() throws Exception {
            given(foreignDeposits.quote(any(Caller.class), any())).willThrow(new AccountNotFoundException(ACCOUNT));

            quoteWith(BODY)
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.title").value("Recurso inexistente"))
                    .andExpect(jsonPath("$.code").value("error.account.not-found"));
        }

        @Test
        @DisplayName("La divisa de la cuenta o un par sin cotización responde 422 Regla de negocio incumplida")
        void theAccountCurrencyOrAPairWithoutRateResponds422() throws Exception {
            given(foreignDeposits.quote(any(Caller.class), any())).willThrow(
                    new UnsupportedCurrencyPairException(Currency.getInstance("GBP"), Currency.getInstance("EUR")));

            quoteWith(BODY)
                    .andExpect(status().isUnprocessableContent())
                    .andExpect(jsonPath("$.title").value("Regla de negocio incumplida"))
                    .andExpect(jsonPath("$.code").value("error.currency-pair.unsupported"))
                    .andExpect(jsonPath("$.detail").value("No se puede cambiar GBP a EUR"));
        }

        @Test
        @DisplayName("Con el proveedor de tipos caído responde 503 Servicio no disponible, sin Retry-After")
        void withTheProviderDownResponds503WithoutRetryAfter() throws Exception {
            given(foreignDeposits.quote(any(Caller.class), any()))
                    .willThrow(new ExchangeRateUnavailableException("tiempo de espera agotado", null));

            quoteWith(BODY)
                    .andExpect(status().isServiceUnavailable())
                    .andExpect(header().doesNotExist("Retry-After"))
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                    .andExpect(jsonPath("$.title").value("Servicio no disponible"))
                    .andExpect(jsonPath("$.code").value("error.exchange-rate.unavailable"))
                    .andExpect(jsonPath("$.detail").value(
                            "El servicio de tipos de cambio no está disponible: inténtalo de nuevo más tarde"));
        }
    }
}
