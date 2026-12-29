package com.dawnrock.ddd.adapter.in.web;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Currency;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.dawnrock.ddd.application.AccountDetails;
import com.dawnrock.ddd.application.AccountNotFoundException;
import com.dawnrock.ddd.application.Caller;
import com.dawnrock.ddd.application.ConversionSummary;
import com.dawnrock.ddd.application.ConvertedDepositCommand;
import com.dawnrock.ddd.application.CurrencyQuoteNotFoundException;
import com.dawnrock.ddd.application.CurrencyQuoteSummary;
import com.dawnrock.ddd.application.ForeignCurrencyDepositCommands;
import com.dawnrock.ddd.application.QuoteDepositCommand;
import com.dawnrock.ddd.application.TransactionSummary;
import com.dawnrock.ddd.domain.model.ExchangeRateUnavailableException;
import com.dawnrock.ddd.domain.model.QuoteAlreadyRedeemedException;
import com.dawnrock.ddd.domain.model.QuoteExpiredException;
import com.dawnrock.ddd.domain.model.UnsupportedCurrencyPairException;

/** Ingreso en otra divisa con cotización desde el detalle de la cuenta (#257), con y sin htmx. */
@WebMvcTest({CurrencyQuoteWebController.class, AccountDetailController.class})
@Import(CurrencyQuoteWebControllerTests.FixedClock.class)
@WithMockUser(username = "admin", roles = "ADMIN")
class CurrencyQuoteWebControllerTests extends AccountWebTestSupport {

    private static final Instant NOW = Instant.parse("2026-12-06T10:00:00Z");

    private static final UUID QUOTE_ID = UUID.fromString("33333333-3333-3333-3333-333333333333");

    @TestConfiguration
    static class FixedClock {
        @Bean
        Clock clock() {
            return Clock.fixed(NOW, ZoneOffset.UTC);
        }
    }

    @MockitoBean
    private ForeignCurrencyDepositCommands foreign;

    private static CurrencyQuoteSummary quote() {
        return new CurrencyQuoteSummary(QUOTE_ID, ACCOUNT_ID, new BigDecimal("100.00"), "GBP",
                new BigDecimal("116.42"), "EUR", new BigDecimal("1.17"), new BigDecimal("0.005"),
                new BigDecimal("1.16415"), LocalDate.of(2026, 12, 5), NOW, NOW.plusSeconds(30));
    }

    private static TransactionSummary converted() {
        return new TransactionSummary(UUID.randomUUID(), "DEPOSIT", new BigDecimal("116.42"), "EUR", NOW, "APPROVED",
                Optional.empty(), Optional.of(new ConversionSummary(new BigDecimal("100.00"), "GBP",
                        new BigDecimal("1.16415"))));
    }

    private MockHttpServletRequestBuilder quoteOf(String amount, String currency) {
        return post("/accounts/" + ACCOUNT_ID + "/currency-quotes").param("amount", amount).param("currency", currency);
    }

    private MockHttpServletRequestBuilder accept() {
        return post("/accounts/" + ACCOUNT_ID + "/converted-deposits").param("quoteId", QUOTE_ID.toString())
                .param("amount", "100.00").param("currency", "GBP");
    }

    @BeforeEach
    void account() {
        when(queries.findAccount(ADMIN, ACCOUNT_ID)).thenReturn(details());
    }

    @Test
    @DisplayName("Superado el límite por operación, el canje vuelve al detalle con el mensaje y no llama al servicio")
    void overTheOperationLimitTheConvertedDepositReturnsToTheDetailWithoutCallingTheService() throws Exception {
        org.mockito.Mockito.doThrow(new com.dawnrock.ddd.adapter.in.TooManyOperationsException(java.time.Duration.ofMinutes(5)))
                .when(rateLimit).check("admin");

        mvc.perform(accept())
                .andExpect(status().isOk())
                .andExpect(view().name("accounts/detail"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.model()
                        .attributeExists("quoteError"));

        org.mockito.Mockito.verifyNoInteractions(foreign);
    }

    @Nested
    @DisplayName("Cotizar el cambio")
    class Cotizar {

        @Test
        @DisplayName("El formulario de ingreso ofrece la divisa de la cuenta primero y luego dólar, libra y franco")
        void theDepositFormOffersTheAccountCurrencyFirstThenDollarPoundAndFranc() throws Exception {
            mvc.perform(get("/accounts/" + ACCOUNT_ID))
                    .andExpect(content().string(org.hamcrest.Matchers.matchesPattern(
                            "(?s).*id=\"deposit-currency\".*value=\"EUR\".*value=\"USD\".*value=\"GBP\".*value=\"CHF\".*")))
                    .andExpect(content().string(containsString("/accounts/" + ACCOUNT_ID + "/currency-quotes")));
        }

        @Test
        @DisplayName("Una cotización válida pinta el panel con importes, tipo con su fecha, margen y caducidad, sin redirigir")
        void aValidQuotePaintsThePanel() throws Exception {
            when(foreign.quote(any(Caller.class), any())).thenReturn(quote());

            mvc.perform(quoteOf("100.00", "GBP"))
                    .andExpect(status().isOk())
                    .andExpect(view().name("accounts/detail"))
                    .andExpect(model().attributeExists("quote"))
                    .andExpect(content().string(containsString("id=\"quote-panel\"")))
                    .andExpect(content().string(containsString("100,00 GBP")))
                    .andExpect(content().string(containsString("116,42 €")))
                    .andExpect(content().string(containsString("1,16415 (tipo del 05/12/2026)")))
                    .andExpect(content().string(containsString("0,5")))
                    .andExpect(content().string(containsString("11:00:30")))
                    .andExpect(content().string(containsString("data-seconds=\"30\"")))
                    .andExpect(content().string(containsString("/accounts/" + ACCOUNT_ID + "/converted-deposits")))
                    .andExpect(content().string(containsString("name=\"quoteId\" value=\"" + QUOTE_ID + "\"")))
                    .andExpect(content().string(containsString("<details id=\"deposit-action\" open=\"open\">")));

            verify(foreign).quote(ADMIN, new QuoteDepositCommand(ACCOUNT_ID, new BigDecimal("100.00"), "GBP"));
        }

        @Test
        @DisplayName("Con htmx responde solo el panel de la cuenta con la cotización")
        void withHtmxItRespondsOnlyThePanel() throws Exception {
            when(foreign.quote(any(Caller.class), any())).thenReturn(quote());

            mvc.perform(htmx(quoteOf("100.00", "GBP")))
                    .andExpect(status().isOk())
                    .andExpect(view().name("accounts/detail :: panel"))
                    .andExpect(content().string(containsString("id=\"quote-panel\"")))
                    .andExpect(content().string(not(containsString("<html"))));
        }

        @Test
        @DisplayName("Los segundos que quedan se calculan con el reloj del servidor, nunca por debajo de cero")
        void theRemainingSecondsComeFromTheServerClock() throws Exception {
            var expired = new CurrencyQuoteSummary(QUOTE_ID, ACCOUNT_ID, new BigDecimal("100.00"), "GBP",
                    new BigDecimal("116.42"), "EUR", new BigDecimal("1.17"), new BigDecimal("0.005"),
                    new BigDecimal("1.16415"), LocalDate.of(2026, 12, 5), NOW.minusSeconds(60), NOW.minusSeconds(5));
            when(foreign.quote(any(Caller.class), any())).thenReturn(expired);

            mvc.perform(quoteOf("100.00", "GBP"))
                    .andExpect(content().string(containsString("data-seconds=\"0\"")));
        }

        @Test
        @DisplayName("Un par no soportado vuelve al formulario con el mensaje del dominio")
        void anUnsupportedPairReturnsToTheFormWithTheDomainMessage() throws Exception {
            var error = new UnsupportedCurrencyPairException(Currency.getInstance("EUR"), Currency.getInstance("EUR"));
            when(foreign.quote(any(Caller.class), any())).thenThrow(error);

            mvc.perform(quoteOf("100.00", "EUR"))
                    .andExpect(status().isOk())
                    .andExpect(view().name("accounts/detail"))
                    .andExpect(model().attributeHasErrors("depositForm"))
                    .andExpect(model().attributeDoesNotExist("quote"))
                    .andExpect(content().string(containsString("No se puede cambiar EUR a EUR")))
                    .andExpect(content().string(containsString("<details id=\"deposit-action\" open=\"open\">")))
                    .andExpect(content().string(containsString("value=\"100.00\"")));
        }

        @Test
        @DisplayName("Un proveedor de tipos caído vuelve al formulario con el mensaje de inténtalo más tarde")
        void anUnavailableProviderReturnsToTheFormWithTheTryLaterMessage() throws Exception {
            when(foreign.quote(any(Caller.class), any()))
                    .thenThrow(new ExchangeRateUnavailableException("timeout", new RuntimeException()));

            mvc.perform(quoteOf("100.00", "GBP"))
                    .andExpect(status().isOk())
                    .andExpect(model().attributeHasErrors("depositForm"))
                    .andExpect(content().string(containsString("inténtalo de nuevo más tarde")));
        }

        @Test
        @DisplayName("En inglés, el mensaje del proveedor caído sale en inglés")
        void inEnglishTheUnavailableProviderMessageComesInEnglish() throws Exception {
            when(foreign.quote(any(Caller.class), any()))
                    .thenThrow(new ExchangeRateUnavailableException("timeout", new RuntimeException()));

            mvc.perform(quoteOf("100.00", "GBP").header("Accept-Language", "en"))
                    .andExpect(content().string(containsString("try again later")));
        }

        @Test
        @DisplayName("Un importe no positivo vuelve al formulario con el error del campo y sin llamar al servicio")
        void aNonPositiveAmountReturnsWithTheFieldErrorWithoutCallingTheService() throws Exception {
            mvc.perform(quoteOf("0", "GBP"))
                    .andExpect(status().isOk())
                    .andExpect(model().attributeHasFieldErrors("depositForm", "amount"))
                    .andExpect(content().string(containsString("El importe debe ser positivo")));

            verify(foreign, never()).quote(any(Caller.class), any());
        }

        @Test
        @DisplayName("Una divisa mal formada vuelve al formulario con el error del campo")
        void aMalformedCurrencyReturnsWithTheFieldError() throws Exception {
            mvc.perform(quoteOf("10.00", "gbp"))
                    .andExpect(model().attributeHasFieldErrors("depositForm", "currency"));

            verify(foreign, never()).quote(any(Caller.class), any());
        }

        @Test
        @DisplayName("Una divisa inexistente vuelve al formulario con el error del command")
        void anUnknownCurrencyReturnsWithTheCommandError() throws Exception {
            mvc.perform(quoteOf("10.00", "XYZ"))
                    .andExpect(model().attributeHasErrors("depositForm"))
                    .andExpect(content().string(containsString("XYZ no es un c")));

            verify(foreign, never()).quote(any(Caller.class), any());
        }

        @Test
        @DisplayName("Cotizar en una cuenta desconocida devuelve la página 404")
        void quotingOnAnUnknownAccountReturnsThe404Page() throws Exception {
            when(foreign.quote(any(Caller.class), any())).thenThrow(new AccountNotFoundException(ACCOUNT_ID));

            mvc.perform(quoteOf("10.00", "GBP"))
                    .andExpect(status().isNotFound())
                    .andExpect(view().name("error/404"));
        }
    }

    @Nested
    @DisplayName("Aceptar la cotización")
    class Aceptar {

        @Test
        @DisplayName("Aceptada, avisa de lo ingresado y del cambio y redirige al detalle")
        void anAcceptedQuoteNoticesTheDepositAndRedirects() throws Exception {
            when(foreign.deposit(any(Caller.class), any())).thenReturn(converted());

            mvc.perform(accept())
                    .andExpect(status().is3xxRedirection())
                    .andExpect(redirectedUrl("/accounts/" + ACCOUNT_ID))
                    .andExpect(flash().attribute("message", "Ingresados 116,42 € (100,00 GBP al tipo 1,16415)"));

            verify(foreign).deposit(ADMIN, new ConvertedDepositCommand(ACCOUNT_ID, QUOTE_ID));
        }

        @Test
        @DisplayName("Con htmx responde el panel con el aviso, sin redirigir")
        void withHtmxItRespondsThePanelWithTheNotice() throws Exception {
            when(foreign.deposit(any(Caller.class), any())).thenReturn(converted());

            mvc.perform(htmx(accept()))
                    .andExpect(status().isOk())
                    .andExpect(view().name("accounts/detail :: panel"))
                    .andExpect(model().attribute("message", "Ingresados 116,42 € (100,00 GBP al tipo 1,16415)"))
                    .andExpect(flash().attributeCount(0))
                    .andExpect(content().string(not(containsString("id=\"quote-panel\""))));
        }

        @Test
        @DisplayName("En inglés, el aviso sale en inglés")
        void inEnglishTheNoticeComesInEnglish() throws Exception {
            when(foreign.deposit(any(Caller.class), any())).thenReturn(converted());

            mvc.perform(accept().header("Accept-Language", "en"))
                    .andExpect(flash().attribute("message", "Deposited €116.42 (£100.00 at rate 1.16415)"));
        }

        @Test
        @DisplayName("Una cotización caducada vuelve al detalle con el mensaje y el botón de volver a cotizar")
        void anExpiredQuoteReturnsWithTheMessageAndTheRequoteButton() throws Exception {
            when(foreign.deposit(any(Caller.class), any())).thenThrow(new QuoteExpiredException(QUOTE_ID));

            mvc.perform(accept())
                    .andExpect(status().isOk())
                    .andExpect(view().name("accounts/detail"))
                    .andExpect(flash().attributeCount(0))
                    .andExpect(content().string(containsString("ha caducado: vuelve a cotizar")))
                    .andExpect(content().string(containsString("Volver a cotizar")))
                    .andExpect(content().string(containsString("/accounts/" + ACCOUNT_ID + "/currency-quotes")))
                    .andExpect(content().string(containsString("name=\"amount\" value=\"100.00\"")))
                    .andExpect(content().string(containsString("name=\"currency\" value=\"GBP\"")));
        }

        @Test
        @DisplayName("Una cotización ya usada responde con el panel (htmx), el mensaje y volver a cotizar")
        void anAlreadyRedeemedQuoteRespondsWithThePanelAndTheMessage() throws Exception {
            when(foreign.deposit(any(Caller.class), any())).thenThrow(new QuoteAlreadyRedeemedException(QUOTE_ID));

            mvc.perform(htmx(accept()))
                    .andExpect(status().isOk())
                    .andExpect(view().name("accounts/detail :: panel"))
                    .andExpect(content().string(containsString("ya se ha usado: vuelve a cotizar")))
                    .andExpect(content().string(containsString("Volver a cotizar")));
        }

        @Test
        @DisplayName("Una cotización desconocida muestra el mensaje en el panel, no la página 404")
        void anUnknownQuoteShowsTheMessageOnThePanelNotThe404Page() throws Exception {
            when(foreign.deposit(any(Caller.class), any())).thenThrow(new CurrencyQuoteNotFoundException(QUOTE_ID));

            mvc.perform(accept())
                    .andExpect(status().isOk())
                    .andExpect(view().name("accounts/detail"))
                    .andExpect(content().string(containsString("No existe la cotización " + QUOTE_ID)))
                    .andExpect(content().string(containsString("Volver a cotizar")));
        }

        @Test
        @DisplayName("Una cuenta desconocida sigue siendo la página 404")
        void anUnknownAccountIsStillThe404Page() throws Exception {
            when(foreign.deposit(any(Caller.class), any())).thenThrow(new AccountNotFoundException(ACCOUNT_ID));

            mvc.perform(accept())
                    .andExpect(status().isNotFound())
                    .andExpect(view().name("error/404"));
        }

        @Test
        @DisplayName("Sin cotización o con un identificador mal formado, no llama al servicio y pide cotizar de nuevo")
        void aMissingOrMalformedQuoteIdDoesNotCallTheServiceAndAsksToRequote() throws Exception {
            mvc.perform(post("/accounts/" + ACCOUNT_ID + "/converted-deposits").param("quoteId", "no-es-uuid"))
                    .andExpect(status().isOk())
                    .andExpect(content().string(containsString("La cotización no es válida")));

            verify(foreign, never()).deposit(any(Caller.class), any());
        }
    }

    @Nested
    @DisplayName("Historial")
    class Historial {

        @Test
        @DisplayName("Un ingreso convertido muestra el importe original y el tipo aplicado")
        void aConvertedDepositShowsTheOriginalAmountAndTheRate() throws Exception {
            when(queries.findAccount(ADMIN, ACCOUNT_ID)).thenReturn(new AccountDetails(ACCOUNT_ID,
                    "ES1234567890123456789012", "Ana Pérez", "", "", "RETAIL", new BigDecimal("266.42"), "EUR",
                    List.of(converted(), transaction("DEPOSIT", "50.00", "APPROVED"))));

            mvc.perform(get("/accounts/" + ACCOUNT_ID))
                    .andExpect(content().string(containsString("Cambiado desde 100,00 GBP al tipo 1,16415")))
                    .andExpect(content().string(containsString("+116,42 €")));
        }

        @Test
        @DisplayName("Un ingreso sin conversión no muestra línea de cambio")
        void aDepositWithoutConversionShowsNoConversionLine() throws Exception {
            when(queries.findAccount(ADMIN, ACCOUNT_ID))
                    .thenReturn(details(transaction("DEPOSIT", "50.00", "APPROVED")));

            mvc.perform(get("/accounts/" + ACCOUNT_ID))
                    .andExpect(content().string(not(containsString("Cambiado desde"))));
        }
    }
}
