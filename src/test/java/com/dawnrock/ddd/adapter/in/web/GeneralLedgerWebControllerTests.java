package com.dawnrock.ddd.adapter.in.web;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.matchesPattern;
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
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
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
import com.dawnrock.ddd.application.FailedEventQueries;
import com.dawnrock.ddd.application.FailedEventSummary;
import com.dawnrock.ddd.application.FailedEventsSummary;
import com.dawnrock.ddd.application.ForbiddenOperationException;
import com.dawnrock.ddd.application.GeneralLedgerQueries;
import com.dawnrock.ddd.application.GeneralLedgerSummary;
import com.dawnrock.ddd.application.LedgerTotals;
import com.dawnrock.ddd.application.ManualEntrySummary;
import com.dawnrock.ddd.application.ManualLineSummary;

/** Pantalla del libro mayor (#259): solo para el administrador; lee el resumen del puerto, simulado aquí. */
@WebMvcTest(GeneralLedgerWebController.class)
@Import({WebFormat.class, WebSecurityConfig.class, SecuritySupport.class, TestUsers.class, GeneralLedgerPage.class})
class GeneralLedgerWebControllerTests {

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private GeneralLedgerQueries ledger;

    @MockitoBean
    private FailedEventQueries failedEvents;

    @BeforeEach
    void nothingIsUndelivered() {
        when(failedEvents.failedEvents(any(Caller.class))).thenReturn(new FailedEventsSummary(0, 0, List.of()));
    }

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

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    @DisplayName("Sin eventos sin entregar, la página no enseña esa sección")
    void withoutUndeliveredEventsThereIsNoSection() throws Exception {
        when(ledger.summary(any(Caller.class))).thenReturn(summary());

        mvc.perform(get("/bank/general-ledger"))
                .andExpect(content().string(not(containsString("undelivered-title"))))
                .andExpect(content().string(not(containsString("failed-events/retry"))));
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    @DisplayName("Con eventos sin entregar, dice cuántos son, los detalla y ofrece reintentarlos")
    void undeliveredEventsAreCountedListedAndCanBeRetried() throws Exception {
        UUID account = UUID.fromString("55555555-5555-5555-5555-555555555555");
        Instant when = Instant.parse("2026-12-07T10:00:00Z");
        when(ledger.summary(any(Caller.class))).thenReturn(summary());
        when(failedEvents.failedEvents(Caller.administrator("admin"))).thenReturn(new FailedEventsSummary(41, 1, List.of(
                new FailedEventSummary("MoneyDeposited", account, when, Optional.empty()),
                new FailedEventSummary("CurrencyExchanged", account, when, Optional.of(when.plusSeconds(1800))))));

        mvc.perform(get("/bank/general-ledger"))
                .andExpect(content().string(containsString("Eventos sin entregar</h2>")))
                .andExpect(content().string(containsString(">41</dd>")))
                .andExpect(content().string(containsString("<td>Ingreso</td>")))
                .andExpect(content().string(containsString("<td>Cambio de divisa</td>")))
                .andExpect(content().string(containsString("href=\"/accounts/" + account + "\"")))
                .andExpect(content().string(containsString(">Sin más intentos</td>")))
                .andExpect(content().string(containsString("07/12/2026 11:30</td>")))
                .andExpect(content().string(containsString("action=\"/bank/general-ledger/failed-events/retry\"")))
                .andExpect(content().string(containsString("name=\"_csrf\"")));
    }

    private static final UUID MANUAL_ID = UUID.fromString("33333333-3333-3333-3333-333333333333");

    private static final UUID REVERSAL_ID = UUID.fromString("44444444-4444-4444-4444-444444444444");

    private static ManualEntrySummary entry(UUID id, String kind, Optional<UUID> reverses, Optional<UUID> reversedBy) {
        return new ManualEntrySummary(id, kind, Instant.parse("2026-12-07T10:00:00Z"), "admin", "Diferencia de caja",
                List.of(new ManualLineSummary("FOREIGN_CURRENCY_POSITION", "DEBIT", new BigDecimal("58.00"),
                                Optional.of(new BigDecimal("50.00")), Optional.of("GBP")),
                        new ManualLineSummary("BANK_EQUITY", "CREDIT", new BigDecimal("58.00"), Optional.empty(),
                                Optional.empty())),
                reverses, reversedBy);
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    @DisplayName("Los asientos manuales están en el modelo y la página muestra el formulario, la lista y los dos totales nuevos")
    void thePageShowsTheManualEntriesTheFormAndTheNewTotals() throws Exception {
        List<ManualEntrySummary> entries = List.of(entry(MANUAL_ID, "MANUAL", Optional.empty(), Optional.empty()));
        when(ledger.summary(any(Caller.class))).thenReturn(summaryWithExpensesAndEquity());
        when(ledger.manualEntries(any(Caller.class))).thenReturn(entries);

        mvc.perform(get("/bank/general-ledger"))
                .andExpect(model().attribute("manualEntries", entries))
                .andExpect(model().attributeExists("manualEntryForm"))
                .andExpect(content().string(containsString("Asientos manuales")))
                .andExpect(content().string(containsString("name=\"debitAccount\"")))
                .andExpect(content().string(containsString("name=\"creditAccount\"")))
                .andExpect(content().string(containsString("name=\"amount\"")))
                .andExpect(content().string(containsString("name=\"foreignAmount\"")))
                .andExpect(content().string(containsString("name=\"foreignCurrency\"")))
                .andExpect(content().string(containsString("name=\"reason\"")))
                .andExpect(content().string(containsString("maxlength=\"500\"")))
                .andExpect(content().string(containsString("Posición en divisa")))
                .andExpect(content().string(containsString("Diferencia de caja")))
                .andExpect(content().string(containsString("50,00 GBP")))
                .andExpect(content().string(containsString("07/12/2026")))
                .andExpect(content().string(containsString("Gastos de explotación")))
                .andExpect(content().string(containsString("12,50 €")))
                .andExpect(content().string(containsString("Capital del banco")))
                .andExpect(content().string(containsString("1.000,00 €")))
                .andExpect(content().string(containsString("/bank/general-ledger/entries/" + MANUAL_ID + "/reversal")))
                .andExpect(content().string(containsString("Anular")));
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    @DisplayName("Un asiento anulado muestra «Anulado» y no ofrece «Anular»; la anulación dice a cuál anula")
    void aReversedEntryHasNoReverseButton() throws Exception {
        when(ledger.summary(any(Caller.class))).thenReturn(summary());
        when(ledger.manualEntries(any(Caller.class))).thenReturn(List.of(
                entry(REVERSAL_ID, "REVERSAL", Optional.of(MANUAL_ID), Optional.empty()),
                entry(MANUAL_ID, "MANUAL", Optional.empty(), Optional.of(REVERSAL_ID))));

        mvc.perform(get("/bank/general-ledger"))
                .andExpect(content().string(containsString("Anulado")))
                .andExpect(content().string(containsString("Anula a 33333333")))
                .andExpect(content().string(not(containsString("/entries/" + MANUAL_ID + "/reversal"))))
                .andExpect(content().string(not(containsString("/entries/" + REVERSAL_ID + "/reversal"))));
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    @DisplayName("Sin asientos manuales, la lista dice que todavía no hay ninguno")
    void withoutManualEntriesItShowsTheEmptyMessage() throws Exception {
        when(ledger.summary(any(Caller.class))).thenReturn(summary());

        mvc.perform(get("/bank/general-ledger"))
                .andExpect(content().string(containsString("Todavía no hay asientos manuales.")));
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    @DisplayName("En inglés, la sección de asientos manuales sale en inglés")
    void inEnglishTheManualSectionComesInEnglish() throws Exception {
        when(ledger.summary(any(Caller.class))).thenReturn(summary());

        mvc.perform(get("/bank/general-ledger").header("Accept-Language", "en"))
                .andExpect(content().string(containsString(">Manual entries</h2>")))
                .andExpect(content().string(containsString("Debit account")))
                .andExpect(content().string(containsString("Operating expenses")))
                .andExpect(content().string(not(containsString("Asientos manuales"))));
    }

    private static GeneralLedgerSummary revaluedSummary() {
        GeneralLedgerSummary base = summary();
        CurrencyLedgerTotals gbp = new CurrencyLedgerTotals("GBP", new BigDecimal("50.00"), new BigDecimal("0.00"),
                new BigDecimal("59.50"), new BigDecimal("0.58"), 2, new BigDecimal("1.50"),
                Optional.of(new BigDecimal("1.19")), Optional.of(LocalDate.of(2026, 12, 7)));
        CurrencyLedgerTotals usd = new CurrencyLedgerTotals("USD", new BigDecimal("10.00"), new BigDecimal("0.00"),
                new BigDecimal("9.00"), new BigDecimal("0.10"), 1);
        LedgerTotals t = base.total();
        return new GeneralLedgerSummary("EUR", List.of(base.currencies().get(0), gbp, usd),
                new LedgerTotals(t.debits(), t.credits(), t.cash(), t.foreignCurrencyPosition(), t.customerDeposits(),
                        t.accountBalances(), t.fxIncome(), t.operatingExpenses(), t.bankEquity(),
                        new BigDecimal("7.77"), new BigDecimal("4.44"), t.entries()));
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    @DisplayName("La página muestra la revalorización y el último tipo de cada divisa, «Sin revalorizar» si no la hay, y la fila del euro vacía")
    void thePageShowsTheRevaluationColumns() throws Exception {
        when(ledger.summary(any(Caller.class))).thenReturn(revaluedSummary());

        mvc.perform(get("/bank/general-ledger"))
                .andExpect(content().string(containsString(">Revalorización<")))
                .andExpect(content().string(containsString(">Último tipo<")))
                .andExpect(content().string(containsString("1,50 €")))
                .andExpect(content().string(containsString("1,19")))
                .andExpect(content().string(containsString("07/12/2026")))
                .andExpect(content().string(containsString("Sin revalorizar")))
                // solo USD está sin revalorizar: ni el euro ni la libra muestran el texto
                .andExpect(content().string(matchesPattern("(?s)(?:(?!Sin revalorizar).)*Sin revalorizar(?:(?!Sin revalorizar).)*")));
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    @DisplayName("La página muestra los totales de ganancias y pérdidas no realizadas y el botón «Revalorizar ahora» con CSRF")
    void thePageShowsTheUnrealizedTotalsAndTheRevalueButton() throws Exception {
        when(ledger.summary(any(Caller.class))).thenReturn(revaluedSummary());

        mvc.perform(get("/bank/general-ledger"))
                .andExpect(content().string(containsString("Ganancias no realizadas por cambio")))
                .andExpect(content().string(containsString("7,77 €")))
                .andExpect(content().string(containsString("Pérdidas no realizadas por cambio")))
                .andExpect(content().string(containsString("4,44 €")))
                .andExpect(content().string(containsString("action=\"/bank/general-ledger/revaluations\"")))
                .andExpect(content().string(containsString("name=\"_csrf\"")))
                .andExpect(content().string(containsString("Revalorizar ahora")));
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    @DisplayName("Los avisos de la revalorización, el de las divisas sin tipo y el error, se pintan en la página")
    void theRevaluationNoticesArePainted() throws Exception {
        when(ledger.summary(any(Caller.class))).thenReturn(summary());

        mvc.perform(get("/bank/general-ledger").flashAttr("message", "Divisas revalorizadas: 2")
                        .flashAttr("noRate", "Sin tipo: JPY").flashAttr("rejection", "Proveedor caído"))
                .andExpect(content().string(containsString("Divisas revalorizadas: 2")))
                .andExpect(content().string(containsString("Sin tipo: JPY")))
                .andExpect(content().string(containsString("Proveedor caído")));
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    @DisplayName("En inglés, las columnas, los totales y el botón de la revalorización salen en inglés")
    void inEnglishTheRevaluationTextsComeInEnglish() throws Exception {
        when(ledger.summary(any(Caller.class))).thenReturn(revaluedSummary());

        mvc.perform(get("/bank/general-ledger").header("Accept-Language", "en"))
                .andExpect(content().string(containsString(">Revaluation<")))
                .andExpect(content().string(containsString("Unrealized FX gains")))
                .andExpect(content().string(containsString("Revalue now")))
                .andExpect(content().string(not(containsString("Revalorizar ahora"))));
    }

    private static GeneralLedgerSummary summaryWithExpensesAndEquity() {
        GeneralLedgerSummary base = summary();
        LedgerTotals t = base.total();
        return new GeneralLedgerSummary("EUR", base.currencies(), new LedgerTotals(t.debits(), t.credits(), t.cash(),
                t.foreignCurrencyPosition(), t.customerDeposits(), t.accountBalances(), t.fxIncome(),
                new BigDecimal("12.50"), new BigDecimal("1000.00"), t.entries()));
    }
}
