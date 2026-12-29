package com.dawnrock.ddd.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.dawnrock.ddd.adapter.in.SecuritySupport;
import com.dawnrock.ddd.adapter.in.TestUsers;
import com.dawnrock.ddd.application.Caller;
import com.dawnrock.ddd.application.FailedEventQueries;
import com.dawnrock.ddd.application.FailedEventsSummary;
import com.dawnrock.ddd.application.ForbiddenOperationException;
import com.dawnrock.ddd.application.GeneralLedgerCommands;
import com.dawnrock.ddd.application.GeneralLedgerQueries;
import com.dawnrock.ddd.application.JournalEntryNotFoundException;
import com.dawnrock.ddd.application.ManualEntrySummary;
import com.dawnrock.ddd.application.ManualLineSummary;
import com.dawnrock.ddd.application.PostManualEntryCommand;
import com.dawnrock.ddd.application.ReverseEntryCommand;
import com.dawnrock.ddd.domain.model.EntryNotReversibleException;
import com.dawnrock.ddd.domain.model.InvalidJournalEntryException;
import com.dawnrock.ddd.domain.model.InvalidValueException;

/** Asientos manuales del libro mayor desde la web (#260): asentar y anular, con los puertos simulados. */
@WebMvcTest({ManualEntryWebController.class, GeneralLedgerWebController.class})
@Import({WebFormat.class, WebSecurityConfig.class, SecuritySupport.class, TestUsers.class, GeneralLedgerPage.class})
class ManualEntryWebControllerTests {

    private static final String ENTRIES = "/bank/general-ledger/entries";

    private static final UUID ENTRY_ID = UUID.fromString("33333333-3333-3333-3333-333333333333");

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private GeneralLedgerCommands commands;

    @MockitoBean
    private GeneralLedgerQueries queries;

    @MockitoBean
    private FailedEventQueries failedEvents;

    @MockitoBean
    private com.dawnrock.ddd.adapter.in.OperationRateLimitGuard rateLimit;

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    @DisplayName("Superado el límite por operación, el asiento vuelve al libro mayor con el mensaje y no llama al servicio")
    void overTheOperationLimitTheManualEntryReturnsToTheLedgerWithoutCallingTheService() throws Exception {
        org.mockito.Mockito.doThrow(new com.dawnrock.ddd.adapter.in.TooManyOperationsException(java.time.Duration.ofMinutes(5)))
                .when(rateLimit).check("admin");

        mvc.perform(postEntry())
                .andExpect(status().isOk())
                .andExpect(view().name("bank/general-ledger"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.model()
                        .attributeHasErrors("manualEntryForm"));

        verifyNoInteractions(commands);
    }

    @BeforeEach
    void stubTheLedger() {
        when(failedEvents.failedEvents(any(Caller.class))).thenReturn(new FailedEventsSummary(0, 0, List.of()));
        when(queries.summary(any(Caller.class))).thenReturn(GeneralLedgerWebControllerTests.summary());
    }

    static ManualEntrySummary posted() {
        return new ManualEntrySummary(ENTRY_ID, "MANUAL", Instant.parse("2026-12-07T10:00:00Z"), "admin",
                "Diferencia de caja",
                List.of(new ManualLineSummary("OPERATING_EXPENSES", "DEBIT", new BigDecimal("12.50"), Optional.empty(),
                                Optional.empty()),
                        new ManualLineSummary("CASH", "CREDIT", new BigDecimal("12.50"), Optional.empty(),
                                Optional.empty())),
                Optional.empty(), Optional.empty());
    }

    private static MockHttpServletRequestBuilder postEntry() {
        return post(ENTRIES).with(csrf()).param("debitAccount", "OPERATING_EXPENSES").param("creditAccount", "CASH")
                .param("amount", "12.50").param("reason", "Diferencia de caja");
    }

    @Nested
    @WithMockUser(username = "admin", roles = "ADMIN")
    @DisplayName("Asentar un asiento manual")
    class Posting {

        @Test
        @DisplayName("El administrador asienta, se redirige al libro mayor con el aviso y el servicio recibe las dos líneas")
        void theAdministratorPostsAndSeesTheNotice() throws Exception {
            when(commands.post(any(Caller.class), any(PostManualEntryCommand.class))).thenReturn(posted());

            mvc.perform(postEntry())
                    .andExpect(status().is3xxRedirection())
                    .andExpect(redirectedUrl("/bank/general-ledger"))
                    .andExpect(flash().attribute("message", containsString("12,50 €")));

            ArgumentCaptor<PostManualEntryCommand> sent = ArgumentCaptor.forClass(PostManualEntryCommand.class);
            verify(commands).post(eq(Caller.administrator("admin")), sent.capture());
            assertThat(sent.getValue().reason()).isEqualTo("Diferencia de caja");
            assertThat(sent.getValue().lines()).extracting("account", "side", "amount")
                    .containsExactly(
                            tuple("OPERATING_EXPENSES", "DEBIT", new BigDecimal("12.50")),
                            tuple("CASH", "CREDIT", new BigDecimal("12.50")));
        }

        @Test
        @DisplayName("El importe en divisa va en la línea de la posición en divisa, sea del lado que sea")
        void theForeignAmountGoesOnThePositionLine() throws Exception {
            when(commands.post(any(Caller.class), any(PostManualEntryCommand.class))).thenReturn(posted());

            mvc.perform(post(ENTRIES).with(csrf()).param("debitAccount", "FOREIGN_CURRENCY_POSITION")
                            .param("creditAccount", "BANK_EQUITY").param("amount", "58.00")
                            .param("foreignAmount", "50.00").param("foreignCurrency", "gbp")
                            .param("reason", "Capital en libras"))
                    .andExpect(status().is3xxRedirection());

            ArgumentCaptor<PostManualEntryCommand> sent = ArgumentCaptor.forClass(PostManualEntryCommand.class);
            verify(commands).post(any(Caller.class), sent.capture());
            assertThat(sent.getValue().lines().get(0).foreignAmount()).contains(new BigDecimal("50.00"));
            assertThat(sent.getValue().lines().get(0).foreignCurrency()).contains("GBP");
            assertThat(sent.getValue().lines().get(1).foreignAmount()).isEmpty();
        }

        @Test
        @DisplayName("Un formulario inválido vuelve a la página con el formulario relleno y sin llamar al servicio")
        void anInvalidFormComesBackWithItsMessages() throws Exception {
            mvc.perform(post(ENTRIES).with(csrf()).param("debitAccount", "OPERATING_EXPENSES")
                            .param("creditAccount", "CASH").param("amount", "-3").param("reason", " "))
                    .andExpect(status().isOk())
                    .andExpect(view().name("bank/general-ledger"))
                    .andExpect(content().string(containsString("El importe debe ser positivo")))
                    .andExpect(content().string(containsString("OPERATING_EXPENSES")));

            verifyNoInteractions(commands);
        }

        @Test
        @DisplayName("Un importe con un exponente enorme vuelve a la página con el error del campo, sin un error del servidor")
        void aHugeExponentAmountComesBackWithTheFieldErrorNotAServerError() throws Exception {
            mvc.perform(post(ENTRIES).with(csrf()).param("debitAccount", "OPERATING_EXPENSES")
                            .param("creditAccount", "CASH").param("amount", "1E50000000").param("reason", "Prueba"))
                    .andExpect(status().isOk())
                    .andExpect(view().name("bank/general-ledger"))
                    .andExpect(content().string(containsString("El importe no puede superar")));

            verifyNoInteractions(commands);
        }

        @Test
        @DisplayName("La misma cuenta en el debe y en el haber se rechaza en el formulario con su propio mensaje")
        void theSameAccountOnBothSidesIsRejectedByTheForm() throws Exception {
            mvc.perform(post(ENTRIES).with(csrf()).param("debitAccount", "CASH").param("creditAccount", "CASH")
                            .param("amount", "5.00").param("reason", "Prueba"))
                    .andExpect(status().isOk())
                    .andExpect(view().name("bank/general-ledger"))
                    .andExpect(content().string(containsString("Elige cuentas distintas para el debe y el haber")));

            verifyNoInteractions(commands);
        }

        @Test
        @DisplayName("Un error de dominio (R43) vuelve a la página con su mensaje y el formulario relleno")
        void aDomainErrorComesBackWithItsMessage() throws Exception {
            when(commands.post(any(Caller.class), any(PostManualEntryCommand.class)))
                    .thenThrow(InvalidJournalEntryException.foreignAmount());

            mvc.perform(postEntry())
                    .andExpect(status().isOk())
                    .andExpect(view().name("bank/general-ledger"))
                    .andExpect(content().string(containsString("Solo una línea de la posición en divisa lleva importe")))
                    .andExpect(content().string(containsString("Diferencia de caja")));
        }

        @Test
        @DisplayName("Un formato rechazado al construir el command vuelve a la página con su mensaje")
        void aRejectedFormatComesBackWithItsMessage() throws Exception {
            when(commands.post(any(Caller.class), any(PostManualEntryCommand.class)))
                    .thenThrow(new InvalidValueException("validation.journal-entry.account", "no"));

            mvc.perform(postEntry())
                    .andExpect(status().isOk())
                    .andExpect(view().name("bank/general-ledger"));
        }
    }

    @Test
    @WithMockUser(username = "ada", roles = "USER")
    @DisplayName("Un cliente recibe la página 403 y el servicio no se toca")
    void aCustomerGetsThe403Page() throws Exception {
        mvc.perform(postEntry())
                .andExpect(status().isForbidden())
                .andExpect(forwardedUrl("/error/403"));

        verifyNoInteractions(commands);
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    @DisplayName("Si el servicio rechaza al llamante, se pinta la página 403")
    void whenTheServiceRejectsTheCallerThe403PageIsShown() throws Exception {
        when(commands.post(any(Caller.class), any(PostManualEntryCommand.class)))
                .thenThrow(ForbiddenOperationException.postJournalEntries());

        mvc.perform(postEntry())
                .andExpect(status().isForbidden())
                .andExpect(view().name("error/403"));
    }

    @Nested
    @WithMockUser(username = "admin", roles = "ADMIN")
    @DisplayName("Anular un asiento manual")
    class Reversing {

        private MockHttpServletRequestBuilder reverse(String reason) {
            return post(ENTRIES + "/" + ENTRY_ID + "/reversal").with(csrf()).param("reason", reason);
        }

        @Test
        @DisplayName("Se anula con su motivo y se redirige al libro mayor con el aviso")
        void reversingSucceeds() throws Exception {
            when(commands.reverse(any(Caller.class), any(ReverseEntryCommand.class))).thenReturn(posted());

            mvc.perform(reverse("Error de importe"))
                    .andExpect(status().is3xxRedirection())
                    .andExpect(redirectedUrl("/bank/general-ledger"))
                    .andExpect(flash().attributeExists("message"));

            verify(commands).reverse(Caller.administrator("admin"), new ReverseEntryCommand(ENTRY_ID, "Error de importe"));
        }

        @Test
        @DisplayName("Un asiento ya anulado (R44) vuelve al libro mayor con el mensaje como aviso de error")
        void anAlreadyReversedEntryIsAnErrorNotice() throws Exception {
            when(commands.reverse(any(Caller.class), any(ReverseEntryCommand.class)))
                    .thenThrow(EntryNotReversibleException.alreadyReversed(ENTRY_ID));

            mvc.perform(reverse("Otra vez"))
                    .andExpect(status().is3xxRedirection())
                    .andExpect(redirectedUrl("/bank/general-ledger"))
                    .andExpect(flash().attribute("rejection", "El asiento " + ENTRY_ID + " ya está anulado"));
        }

        @Test
        @DisplayName("Un motivo en blanco es un aviso de error y no llega al servicio")
        void aBlankReasonIsAnErrorNotice() throws Exception {
            mvc.perform(reverse(" "))
                    .andExpect(status().is3xxRedirection())
                    .andExpect(redirectedUrl("/bank/general-ledger"))
                    .andExpect(flash().attributeExists("rejection"));

            verifyNoInteractions(commands);
        }

        @Test
        @DisplayName("Un asiento desconocido da la página 404")
        void anUnknownEntryIsA404() throws Exception {
            when(commands.reverse(any(Caller.class), any(ReverseEntryCommand.class)))
                    .thenThrow(new JournalEntryNotFoundException(ENTRY_ID));

            mvc.perform(reverse("Motivo"))
                    .andExpect(status().isNotFound())
                    .andExpect(view().name("error/404"));
        }

        @Test
        @WithMockUser(username = "ada", roles = "USER")
        @DisplayName("Un cliente recibe la página 403")
        void aCustomerGetsThe403Page() throws Exception {
            mvc.perform(reverse("Motivo"))
                    .andExpect(status().isForbidden());

            verifyNoInteractions(commands);
        }
    }
}
