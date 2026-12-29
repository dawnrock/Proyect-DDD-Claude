package com.dawnrock.ddd.adapter.in.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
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

import com.dawnrock.ddd.adapter.in.OperationRateLimitGuard;
import com.dawnrock.ddd.adapter.in.SecuritySupport;
import com.dawnrock.ddd.adapter.in.TestUsers;
import com.dawnrock.ddd.adapter.in.TooManyOperationsException;
import com.dawnrock.ddd.application.Caller;
import com.dawnrock.ddd.application.ForbiddenOperationException;
import com.dawnrock.ddd.application.GeneralLedgerCommands;
import com.dawnrock.ddd.application.GeneralLedgerQueries;
import com.dawnrock.ddd.application.JournalEntryNotFoundException;
import com.dawnrock.ddd.application.ManualEntrySummary;
import com.dawnrock.ddd.application.ManualLineSummary;
import com.dawnrock.ddd.application.PostManualEntryCommand;
import com.dawnrock.ddd.application.RevaluationCommands;
import com.dawnrock.ddd.application.ReverseEntryCommand;
import com.dawnrock.ddd.domain.model.EntryNotReversibleException;
import com.dawnrock.ddd.domain.model.InvalidJournalEntryException;

@WithMockUser(username = "admin", roles = "ADMIN")
@WebMvcTest(GeneralLedgerController.class)
@Import({ApiSecurityConfig.class, SecuritySupport.class, TestUsers.class})
@DisplayName("Asientos manuales: /api/bank/general-ledger/entries")
class ManualJournalEntryControllerTests {

    private static final String ENTRIES = "/api/bank/general-ledger/entries";
    private static final UUID ID = UUID.fromString("11111111-2222-3333-4444-555555555555");
    private static final UUID OTHER = UUID.fromString("66666666-7777-8888-9999-000000000000");
    private static final Instant AT = Instant.parse("2026-12-07T10:15:30Z");
    private static final String CASH_DIFFERENCE = """
            {"reason": "Descuadre de caja", "lines": [
              {"account": "OPERATING_EXPENSES", "side": "DEBIT", "amount": 10.00},
              {"account": "CASH", "side": "CREDIT", "amount": 10.00}]}""";

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private GeneralLedgerQueries queries;

    @MockitoBean
    private GeneralLedgerCommands commands;

    @MockitoBean
    private RevaluationCommands revaluations;

    @MockitoBean
    private OperationRateLimitGuard rateLimit;

    @Test
    @DisplayName("Un asiento manual que supera el límite por operación responde 429 con Retry-After y no llega al puerto")
    void aManualEntryOverTheOperationLimitResponds429() throws Exception {
        doThrow(new TooManyOperationsException(Duration.ofSeconds(30)))
                .when(rateLimit).check(eq("admin"));

        mvc.perform(post(ENTRIES).contentType(MediaType.APPLICATION_JSON).content(CASH_DIFFERENCE))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", "30"))
                .andExpect(jsonPath("$.title").value("Demasiadas operaciones"));

        verifyNoInteractions(commands);
    }

    private static ManualEntrySummary manual(Optional<UUID> reversedBy) {
        return new ManualEntrySummary(ID, "MANUAL", AT, "admin", "Descuadre de caja", List.of(
                new ManualLineSummary("OPERATING_EXPENSES", "DEBIT", new BigDecimal("10.00"), Optional.empty(),
                        Optional.empty()),
                new ManualLineSummary("CASH", "CREDIT", new BigDecimal("10.00"), Optional.empty(), Optional.empty())),
                Optional.empty(), reversedBy);
    }

    private static ManualEntrySummary reversal() {
        return new ManualEntrySummary(OTHER, "REVERSAL", AT.plusSeconds(60), "admin", "Error", List.of(
                new ManualLineSummary("OPERATING_EXPENSES", "CREDIT", new BigDecimal("10.00"), Optional.empty(),
                        Optional.empty()),
                new ManualLineSummary("CASH", "DEBIT", new BigDecimal("10.00"), Optional.empty(), Optional.empty())),
                Optional.of(ID), Optional.empty());
    }

    @Nested
    @DisplayName("GET: la lista")
    class Listing {

        @Test
        @DisplayName("El administrador recibe 200 con los asientos; reverses y reversedBy solo aparecen si los hay")
        void theAdministratorGets200WithTheEntries() throws Exception {
            given(queries.manualEntries(any(Caller.class))).willReturn(List.of(reversal(), manual(Optional.of(OTHER))));

            mvc.perform(get(ENTRIES))
                    .andExpect(status().isOk())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                    .andExpect(jsonPath("$.length()").value(2))
                    .andExpect(jsonPath("$[0].id").value(OTHER.toString()))
                    .andExpect(jsonPath("$[0].kind").value("REVERSAL"))
                    .andExpect(jsonPath("$[0].reverses").value(ID.toString()))
                    .andExpect(jsonPath("$[0].reversedBy").doesNotExist())
                    .andExpect(jsonPath("$[1].kind").value("MANUAL"))
                    .andExpect(jsonPath("$[1].postedBy").value("admin"))
                    .andExpect(jsonPath("$[1].reason").value("Descuadre de caja"))
                    .andExpect(jsonPath("$[1].bookedAt").value("2026-12-07T10:15:30Z"))
                    .andExpect(jsonPath("$[1].reverses").doesNotExist())
                    .andExpect(jsonPath("$[1].reversedBy").value(OTHER.toString()))
                    .andExpect(jsonPath("$[1].lines.length()").value(2))
                    .andExpect(jsonPath("$[1].lines[0].account").value("OPERATING_EXPENSES"))
                    .andExpect(jsonPath("$[1].lines[0].side").value("DEBIT"))
                    .andExpect(jsonPath("$[1].lines[0].amount").value(10.00))
                    .andExpect(jsonPath("$[1].lines[0].foreignAmount").doesNotExist())
                    .andExpect(jsonPath("$[1].lines[0].foreignCurrency").doesNotExist());

            verify(queries).manualEntries(Caller.administrator("admin"));
        }

        @Test
        @DisplayName("Una línea de la posición en divisa lleva su importe y su divisa")
        void aPositionLineCarriesItsForeignAmountAndCurrency() throws Exception {
            given(queries.manualEntries(any(Caller.class))).willReturn(List.of(new ManualEntrySummary(ID, "MANUAL", AT,
                    "admin", "Ajuste", List.of(new ManualLineSummary("FOREIGN_CURRENCY_POSITION", "DEBIT",
                            new BigDecimal("117.00"), Optional.of(new BigDecimal("100.00")), Optional.of("GBP")),
                    new ManualLineSummary("BANK_EQUITY", "CREDIT", new BigDecimal("117.00"), Optional.empty(),
                            Optional.empty())), Optional.empty(), Optional.empty())));

            mvc.perform(get(ENTRIES))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$[0].lines[0].foreignAmount").value(100.00))
                    .andExpect(jsonPath("$[0].lines[0].foreignCurrency").value("GBP"))
                    .andExpect(jsonPath("$[0].lines[1].foreignAmount").doesNotExist());
        }

        @Test
        @DisplayName("Sin asientos manuales responde 200 con una lista vacía")
        void withoutEntriesItRespondsWithAnEmptyList() throws Exception {
            given(queries.manualEntries(any(Caller.class))).willReturn(List.of());

            mvc.perform(get(ENTRIES)).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        }

        @Test
        @WithMockUser(username = "ada", roles = "USER")
        @DisplayName("Un cliente recibe 403 y no llama al servicio")
        void aCustomerGets403() throws Exception {
            mvc.perform(get(ENTRIES)).andExpect(status().isForbidden());

            verifyNoInteractions(queries, commands);
        }

        @Test
        @WithAnonymousUser
        @DisplayName("Sin credenciales responde 401")
        void withoutCredentialsItIs401() throws Exception {
            mvc.perform(get(ENTRIES)).andExpect(status().isUnauthorized());

            verifyNoInteractions(queries, commands);
        }

        @Test
        @DisplayName("Si el servicio lanza ForbiddenOperationException la respuesta es 403 con su código")
        void whenTheServiceForbidsItIs403() throws Exception {
            given(queries.manualEntries(any(Caller.class))).willThrow(ForbiddenOperationException.viewGeneralLedger());

            mvc.perform(get(ENTRIES))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("error.forbidden.general-ledger"));
        }
    }

    @Nested
    @DisplayName("POST: asentar")
    class Posting {

        @Test
        @DisplayName("Un asiento válido responde 201 con el asiento, sin Location, y llama al servicio con el command")
        void aValidEntryIs201WithoutLocation() throws Exception {
            given(commands.post(any(Caller.class), any(PostManualEntryCommand.class))).willReturn(manual(Optional.empty()));

            mvc.perform(post(ENTRIES).contentType(MediaType.APPLICATION_JSON).content(CASH_DIFFERENCE))
                    .andExpect(status().isCreated())
                    .andExpect(header().doesNotExist("Location"))
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                    .andExpect(jsonPath("$.id").value(ID.toString()))
                    .andExpect(jsonPath("$.kind").value("MANUAL"))
                    .andExpect(jsonPath("$.reverses").doesNotExist())
                    .andExpect(jsonPath("$.reversedBy").doesNotExist())
                    .andExpect(content().string(not(containsString("reverses"))))
                    .andExpect(content().string(not(containsString("reversedBy"))))
                    .andExpect(content().string(not(containsString("foreign"))))
                    .andExpect(jsonPath("$.lines.length()").value(2));

            ArgumentCaptor<PostManualEntryCommand> command = ArgumentCaptor.forClass(PostManualEntryCommand.class);
            verify(commands).post(any(Caller.class), command.capture());
            assertThat(command.getValue().reason()).isEqualTo("Descuadre de caja");
            assertThat(command.getValue().lines()).hasSize(2);
            assertThat(command.getValue().lines().get(0).account()).isEqualTo("OPERATING_EXPENSES");
            assertThat(command.getValue().lines().get(0).side()).isEqualTo("DEBIT");
            assertThat(command.getValue().lines().get(0).amount()).isEqualByComparingTo("10.00");
            assertThat(command.getValue().lines().get(0).foreignAmount()).isEmpty();
        }

        @Test
        @DisplayName("El importe en divisa y su divisa llegan al command")
        void theForeignAmountAndCurrencyReachTheCommand() throws Exception {
            given(commands.post(any(Caller.class), any(PostManualEntryCommand.class))).willReturn(manual(Optional.empty()));

            mvc.perform(post(ENTRIES).contentType(MediaType.APPLICATION_JSON).content("""
                    {"reason": "Ajuste", "lines": [
                      {"account": "FOREIGN_CURRENCY_POSITION", "side": "DEBIT", "amount": 117.00,
                       "foreignAmount": 100.00, "foreignCurrency": "GBP"},
                      {"account": "BANK_EQUITY", "side": "CREDIT", "amount": 117.00}]}"""))
                    .andExpect(status().isCreated());

            ArgumentCaptor<PostManualEntryCommand> command = ArgumentCaptor.forClass(PostManualEntryCommand.class);
            verify(commands).post(any(Caller.class), command.capture());
            assertThat(command.getValue().lines().get(0).foreignAmount()).hasValueSatisfying(
                    amount -> assertThat(amount).isEqualByComparingTo("100.00"));
            assertThat(command.getValue().lines().get(0).foreignCurrency()).contains("GBP");
        }

        @ParameterizedTest
        @ValueSource(strings = {
                "{\"lines\": []}",
                "{\"reason\": \"\", \"lines\": []}",
                "{\"reason\": \"   \", \"lines\": []}",
                "{\"reason\": \"Ajuste\"}",
                "{\"reason\": \"Ajuste\", \"lines\": [{\"account\": \"CUSTOMER_DEPOSITS\", \"side\": \"DEBIT\", \"amount\": 10}]}",
                "{\"reason\": \"Ajuste\", \"lines\": [{\"account\": \"CASH\", \"side\": \"LEFT\", \"amount\": 10}]}",
                "{\"reason\": \"Ajuste\", \"lines\": [{\"account\": \"CASH\", \"side\": \"DEBIT\"}]}",
                "{\"reason\": \"Ajuste\", \"lines\": [{\"account\": \"CASH\", \"side\": \"DEBIT\", \"amount\": 0}]}",
                "{\"reason\": \"Ajuste\", \"lines\": [{\"account\": \"CASH\", \"side\": \"DEBIT\", \"amount\": -5}]}",
                "{\"reason\": \"Ajuste\", \"lines\": [{\"account\": \"CASH\", \"side\": \"DEBIT\", \"amount\": 1000000000}]}",
                "{\"reason\": \"Ajuste\", \"lines\": [{\"account\": \"CASH\", \"side\": \"DEBIT\", \"amount\": 5, \"foreignAmount\": -1, \"foreignCurrency\": \"GBP\"}]}",
                "{\"reason\": \"Ajuste\", \"lines\": [{\"account\": \"CASH\", \"side\": \"DEBIT\", \"amount\": 5, \"foreignAmount\": 1, \"foreignCurrency\": \"gbp\"}]}",
                "{\"reason\": \"Ajuste\", \"lines\": [null]}"})
        @DisplayName("Un cuerpo que no pasa Bean Validation responde 400 con los errores por campo y no llama al servicio")
        void anInvalidBodyIs400(String body) throws Exception {
            mvc.perform(post(ENTRIES).contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("request.invalid-fields"))
                    .andExpect(jsonPath("$.errors").isNotEmpty());

            verifyNoInteractions(commands);
        }

        @Test
        @DisplayName("Un motivo de más de 500 caracteres, o más de 20 líneas, responde 400")
        void aTooLongReasonOrTooManyLinesIs400() throws Exception {
            String line = "{\"account\": \"CASH\", \"side\": \"DEBIT\", \"amount\": 1}";
            String tooManyLines = "{\"reason\": \"Ajuste\", \"lines\": [" + String.join(",", java.util.Collections.nCopies(21, line))
                    + "]}";

            mvc.perform(post(ENTRIES).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"reason\": \"" + "a".repeat(501) + "\", \"lines\": []}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors.reason").value("Indica un motivo de 500 caracteres como mucho"));
            mvc.perform(post(ENTRIES).contentType(MediaType.APPLICATION_JSON).content(tooManyLines))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors.lines").value("Un asiento manual tiene como mucho 20 líneas"));

            verifyNoInteractions(commands);
        }

        @Test
        @DisplayName("Un importe en divisa sin divisa lo rechaza el command: 400 con su código")
        void aForeignAmountWithoutCurrencyIsRejectedByTheCommand() throws Exception {
            mvc.perform(post(ENTRIES).contentType(MediaType.APPLICATION_JSON).content("""
                    {"reason": "Ajuste", "lines": [
                      {"account": "FOREIGN_CURRENCY_POSITION", "side": "DEBIT", "amount": 117.00, "foreignAmount": 100.00},
                      {"account": "BANK_EQUITY", "side": "CREDIT", "amount": 117.00}]}"""))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("validation.journal-entry.foreign-amount"));

            verifyNoInteractions(commands);
        }

        @ParameterizedTest
        @ValueSource(strings = {"false", "0", "[]"})
        @DisplayName("Un motivo que no es texto (booleano, número o lista) es un 400, sin convertirlo en texto")
        void aReasonThatIsNotTextIs400(String reason) throws Exception {
            mvc.perform(post(ENTRIES).contentType(MediaType.APPLICATION_JSON).content("""
                    {"reason": %s, "lines": [
                      {"account": "OPERATING_EXPENSES", "side": "DEBIT", "amount": 10.00},
                      {"account": "CASH", "side": "CREDIT", "amount": 10.00}]}""".formatted(reason)))
                    .andExpect(status().isBadRequest());

            verifyNoInteractions(commands);
        }

        @Test
        @DisplayName("Una divisa que no es ISO 4217 lo rechaza el command: 400 con su código")
        void aCurrencyThatIsNotIsoIsRejectedByTheCommand() throws Exception {
            mvc.perform(post(ENTRIES).contentType(MediaType.APPLICATION_JSON).content("""
                    {"reason": "Ajuste", "lines": [
                      {"account": "FOREIGN_CURRENCY_POSITION", "side": "DEBIT", "amount": 117.00,
                       "foreignAmount": 100.00, "foreignCurrency": "XXZ"},
                      {"account": "BANK_EQUITY", "side": "CREDIT", "amount": 117.00}]}"""))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("error.currency.invalid"));
        }

        @Test
        @DisplayName("Un JSON mal formado responde 400 y un cuerpo que no es JSON, 415")
        void aMalformedBodyIs400AndANonJsonBodyIs415() throws Exception {
            mvc.perform(post(ENTRIES).contentType(MediaType.APPLICATION_JSON).content("{"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("request.malformed"));
            mvc.perform(post(ENTRIES).contentType(MediaType.TEXT_PLAIN).content("hola"))
                    .andExpect(status().isUnsupportedMediaType());

            verifyNoInteractions(commands);
        }

        @Test
        @DisplayName("Una regla R43 que rompe el asiento responde 422 con su código")
        void anEntryThatBreaksR43Is422() throws Exception {
            given(commands.post(any(Caller.class), any(PostManualEntryCommand.class)))
                    .willThrow(InvalidJournalEntryException.unbalanced());

            mvc.perform(post(ENTRIES).contentType(MediaType.APPLICATION_JSON).content(CASH_DIFFERENCE))
                    .andExpect(status().isUnprocessableContent())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                    .andExpect(jsonPath("$.code").value("error.journal-entry.unbalanced"));
        }

        @Test
        @WithMockUser(username = "ada", roles = "USER")
        @DisplayName("Un cliente recibe 403 y no llama al servicio")
        void aCustomerGets403() throws Exception {
            mvc.perform(post(ENTRIES).contentType(MediaType.APPLICATION_JSON).content(CASH_DIFFERENCE))
                    .andExpect(status().isForbidden());

            verifyNoInteractions(commands);
        }

        @Test
        @DisplayName("Si el servicio lanza ForbiddenOperationException la respuesta es 403 con su código")
        void whenTheServiceForbidsItIs403() throws Exception {
            given(commands.post(any(Caller.class), any(PostManualEntryCommand.class)))
                    .willThrow(ForbiddenOperationException.postJournalEntries());

            mvc.perform(post(ENTRIES).contentType(MediaType.APPLICATION_JSON).content(CASH_DIFFERENCE))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("error.forbidden.journal-entries"));
        }

        @Test
        @WithAnonymousUser
        @DisplayName("Sin credenciales responde 401")
        void withoutCredentialsItIs401() throws Exception {
            mvc.perform(post(ENTRIES).contentType(MediaType.APPLICATION_JSON).content(CASH_DIFFERENCE))
                    .andExpect(status().isUnauthorized());

            verifyNoInteractions(commands);
        }
    }

    @Nested
    @DisplayName("POST …/{id}/reversal: anular")
    class Reversing {

        private final String path = ENTRIES + "/" + ID + "/reversal";

        @Test
        @DisplayName("Una anulación válida responde 201 con la anulación, sin Location, y llama al servicio con el command")
        void aValidReversalIs201WithoutLocation() throws Exception {
            given(commands.reverse(any(Caller.class), any(ReverseEntryCommand.class))).willReturn(reversal());

            mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content("{\"reason\": \"Error\"}"))
                    .andExpect(status().isCreated())
                    .andExpect(header().doesNotExist("Location"))
                    .andExpect(jsonPath("$.kind").value("REVERSAL"))
                    .andExpect(jsonPath("$.reverses").value(ID.toString()))
                    .andExpect(jsonPath("$.reversedBy").doesNotExist());

            verify(commands).reverse(Caller.administrator("admin"), new ReverseEntryCommand(ID, "Error"));
        }

        @ParameterizedTest
        @ValueSource(strings = {"{}", "{\"reason\": \"\"}", "{\"reason\": \"  \"}"})
        @DisplayName("Un motivo ausente o en blanco responde 400 y no llama al servicio")
        void aMissingOrBlankReasonIs400(String body) throws Exception {
            mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors.reason").exists());

            verifyNoInteractions(commands);
        }

        @Test
        @DisplayName("Un motivo de anulación que no es texto es un 400")
        void aReversalReasonThatIsNotTextIs400() throws Exception {
            mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content("{\"reason\": true}"))
                    .andExpect(status().isBadRequest());

            verifyNoInteractions(commands);
        }

        @Test
        @DisplayName("Un motivo de más de 500 caracteres responde 400")
        void aTooLongReasonIs400() throws Exception {
            mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"reason\": \"" + "a".repeat(501) + "\"}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors.reason").exists());

            verifyNoInteractions(commands);
        }

        @Test
        @DisplayName("Un id que no es un UUID responde 400")
        void anIdThatIsNotAUuidIs400() throws Exception {
            mvc.perform(post(ENTRIES + "/no-es-un-uuid/reversal").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"reason\": \"Error\"}"))
                    .andExpect(status().isBadRequest());

            verifyNoInteractions(commands);
        }

        @Test
        @DisplayName("Un asiento que no existe responde 404 con su código")
        void anUnknownEntryIs404() throws Exception {
            given(commands.reverse(any(Caller.class), any(ReverseEntryCommand.class)))
                    .willThrow(new JournalEntryNotFoundException(ID));

            mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content("{\"reason\": \"Error\"}"))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("error.journal-entry.not-found"));
        }

        @Test
        @DisplayName("Un asiento que no es manual o ya está anulado responde 422 con su código")
        void aNotManualOrAlreadyReversedEntryIs422() throws Exception {
            given(commands.reverse(any(Caller.class), any(ReverseEntryCommand.class)))
                    .willThrow(EntryNotReversibleException.notManual(ID))
                    .willThrow(EntryNotReversibleException.alreadyReversed(ID));

            mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content("{\"reason\": \"Error\"}"))
                    .andExpect(status().isUnprocessableContent())
                    .andExpect(jsonPath("$.code").value("error.journal-entry.not-manual"));
            mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content("{\"reason\": \"Error\"}"))
                    .andExpect(status().isUnprocessableContent())
                    .andExpect(jsonPath("$.code").value("error.journal-entry.already-reversed"));
        }

        @Test
        @WithMockUser(username = "ada", roles = "USER")
        @DisplayName("Un cliente recibe 403 y no llama al servicio")
        void aCustomerGets403() throws Exception {
            mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content("{\"reason\": \"Error\"}"))
                    .andExpect(status().isForbidden());

            verifyNoInteractions(commands);
        }

        @Test
        @DisplayName("Un cuerpo que no es JSON responde 415")
        void aNonJsonBodyIs415() throws Exception {
            mvc.perform(post(path).contentType(MediaType.TEXT_PLAIN).content("Error"))
                    .andExpect(status().isUnsupportedMediaType());
        }
    }
}
