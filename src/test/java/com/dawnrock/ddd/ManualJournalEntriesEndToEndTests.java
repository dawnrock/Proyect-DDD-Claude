package com.dawnrock.ddd;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;

import com.dawnrock.ddd.application.Caller;
import com.dawnrock.ddd.application.GeneralLedgerQueries;
import com.dawnrock.ddd.application.LedgerTotals;
import com.dawnrock.ddd.application.ManualEntrySummary;
import com.dawnrock.ddd.support.ApiTokens;
import com.dawnrock.ddd.support.BrowserSessions;

/**
 * Los asientos manuales de extremo a extremo por los dos lados (#260, T12), con el servicio real y la base de datos: el
 * administrador asienta un descuadre de caja en la web y lo anula por la API REST; el libro lo refleja y lo deshace sin
 * tocar los depósitos de clientes (R42, R43, R44). Un cliente no puede por ninguno de los dos lados (R41).
 *
 * <p>Las cifras se comparan con las de antes del asiento: la base de datos en memoria es compartida con otros tests.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = {
        "app.events.outbox.relay-interval=1h",
        "app.security.users[0].username=admin",
        "app.security.users[0].password-hash=" + DddLabApplicationTests.DEMO_HASH,
        "app.security.users[0].role=ADMIN",
        "app.security.users[1].username=journal-customer",
        "app.security.users[1].password-hash=" + DddLabApplicationTests.DEMO_HASH,
        "app.security.users[1].role=USER"})
class ManualJournalEntriesEndToEndTests {

    private static final Caller ADMIN = Caller.administrator("admin");
    private static final BigDecimal TEN = new BigDecimal("10.00");

    @LocalServerPort
    private int port;

    @Autowired
    private GeneralLedgerQueries ledger;

    private final HttpClient http = HttpClient.newHttpClient();

    @Test
    @DisplayName("El administrador asienta un descuadre de caja en la web, lo anula por REST y el libro vuelve a sus cifras sin tocar los depósitos")
    void theAdministratorPostsOnTheWebAndReversesThroughTheApi() throws Exception {
        String reason = "Descuadre de caja " + UUID.randomUUID();
        LedgerTotals before = ledger.summary(ADMIN).total();

        HttpClient browser = signedIn("admin");
        HttpResponse<String> posted = postForm(browser, "/bank/general-ledger/entries",
                "debitAccount=OPERATING_EXPENSES&creditAccount=CASH&amount=10.00&reason="
                        + URLEncoder.encode(reason, StandardCharsets.UTF_8));
        ManualEntrySummary entry = ledger.manualEntries(ADMIN).stream()
                .filter(candidate -> candidate.reason().equals(reason)).findFirst().orElseThrow();
        LedgerTotals afterPosting = ledger.summary(ADMIN).total();

        HttpResponse<String> reversal = reverseThroughTheApi(entry.id(), "admin");
        LedgerTotals afterReversal = ledger.summary(ADMIN).total();
        HttpResponse<String> secondReversal = reverseThroughTheApi(entry.id(), "admin");

        assertThat(posted.statusCode()).isEqualTo(302);
        assertThat(entry.kind()).isEqualTo("MANUAL");
        assertThat(entry.postedBy()).isEqualTo("admin");
        assertThat(afterPosting.operatingExpenses()).isEqualByComparingTo(before.operatingExpenses().add(TEN));
        assertThat(afterPosting.cash()).isEqualByComparingTo(before.cash().subtract(TEN));
        assertThat(afterPosting.customerDeposits()).isEqualByComparingTo(before.customerDeposits());
        assertThat(afterPosting.debits()).isEqualByComparingTo(afterPosting.credits());
        assertThat(reversal.statusCode()).isEqualTo(201);
        assertThat(reversal.body()).contains("\"kind\":\"REVERSAL\"").contains("\"reverses\":\"" + entry.id() + "\"");
        assertThat(afterReversal.operatingExpenses()).isEqualByComparingTo(before.operatingExpenses());
        assertThat(afterReversal.cash()).isEqualByComparingTo(before.cash());
        assertThat(afterReversal.customerDeposits()).isEqualByComparingTo(before.customerDeposits());
        assertThat(afterReversal.debits()).isEqualByComparingTo(afterReversal.credits());
        assertThat(secondReversal.statusCode()).isEqualTo(422);
        assertThat(secondReversal.body()).contains("error.journal-entry.already-reversed");
        assertThat(ledger.manualEntries(ADMIN)).filteredOn(candidate -> candidate.id().equals(entry.id()))
                .singleElement().satisfies(reversed -> assertThat(reversed.reversible()).isFalse());
    }

    @Test
    @DisplayName("Un cliente no puede asentar asientos manuales: 403 en REST y la página 403 en la web")
    void aCustomerCanPostNeitherOnTheWebNorThroughTheApi() throws Exception {
        HttpResponse<String> api = http.send(HttpRequest.newBuilder(URI.create(base()
                        + "/api/bank/general-ledger/entries"))
                .header("Authorization", ApiTokens.bearer(http, base(), "journal-customer",
                        DddLabApplicationTests.PASSWORD))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("""
                        {"reason":"Intento","lines":[{"account":"OPERATING_EXPENSES","side":"DEBIT","amount":1},
                        {"account":"CASH","side":"CREDIT","amount":1}]}"""))
                .build(), HttpResponse.BodyHandlers.ofString());
        HttpResponse<String> page = postForm(signedIn("journal-customer"), "/bank/general-ledger/entries",
                "debitAccount=OPERATING_EXPENSES&creditAccount=CASH&amount=1.00&reason=Intento");

        assertThat(api.statusCode()).isEqualTo(403);
        assertThat(page.statusCode()).isEqualTo(403);
    }

    private HttpResponse<String> reverseThroughTheApi(UUID entryId, String username) throws Exception {
        return http.send(HttpRequest.newBuilder(URI.create(base()
                        + "/api/bank/general-ledger/entries/" + entryId + "/reversal"))
                .header("Authorization", ApiTokens.bearer(http, base(), username, DddLabApplicationTests.PASSWORD))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{\"reason\":\"Asentado por error\"}"))
                .build(), HttpResponse.BodyHandlers.ofString());
    }

    /** Envía un formulario con el token CSRF de la página de inicio de la sesión. */
    private HttpResponse<String> postForm(HttpClient browser, String path, String body) throws Exception {
        String csrf = BrowserSessions.csrfToken(browser, base(), "/");
        return browser.send(HttpRequest.newBuilder(URI.create(base() + path))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(body + "&_csrf=" + csrf))
                .build(), HttpResponse.BodyHandlers.ofString());
    }

    /** Un navegador con la sesión iniciada en el formulario de acceso. */
    private HttpClient signedIn(String username) throws Exception {
        return BrowserSessions.signedIn(base(), username, DddLabApplicationTests.PASSWORD);
    }

    private HttpRequest.Builder get(String path) {
        return HttpRequest.newBuilder(URI.create(base() + path)).GET();
    }

    private String base() {
        return "http://localhost:" + port;
    }
}
