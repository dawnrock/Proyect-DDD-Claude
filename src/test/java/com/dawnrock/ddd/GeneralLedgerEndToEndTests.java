package com.dawnrock.ddd;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.net.CookieManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;

import com.dawnrock.ddd.adapter.out.event.OutboxRelay;
import com.dawnrock.ddd.application.AccountOpeningCommands;
import com.dawnrock.ddd.application.Caller;
import com.dawnrock.ddd.application.ConvertedDepositCommand;
import com.dawnrock.ddd.application.CurrencyQuoteSummary;
import com.dawnrock.ddd.application.DepositCommand;
import com.dawnrock.ddd.application.ForeignCurrencyDepositCommands;
import com.dawnrock.ddd.application.GeneralLedgerQueries;
import com.dawnrock.ddd.application.GeneralLedgerSummary;
import com.dawnrock.ddd.application.MoneyMovementCommands;
import com.dawnrock.ddd.application.OpenAccountCommand;
import com.dawnrock.ddd.application.QuoteDepositCommand;
import com.dawnrock.ddd.support.ApiTokens;

/**
 * El libro mayor de extremo a extremo por los dos lados (#259, T16): los movimientos reales pasan por el outbox al libro
 * y el administrador ve las mismas cifras en la pantalla y en la API REST, con el servicio real en lugar del simulado.
 * Un cliente no lo ve por ninguno de los dos lados (R41).
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = {
        "app.events.outbox.relay-interval=1h",
        "app.security.users[0].username=admin",
        "app.security.users[0].password-hash=" + DddLabApplicationTests.DEMO_HASH,
        "app.security.users[0].role=ADMIN",
        "app.security.users[1].username=ledger-customer",
        "app.security.users[1].password-hash=" + DddLabApplicationTests.DEMO_HASH,
        "app.security.users[1].role=USER"})
class GeneralLedgerEndToEndTests {

    private static final Caller ADMIN = Caller.administrator("admin");
    private static final Pattern CSRF = Pattern.compile("name=\"_csrf\" value=\"([^\"]+)\"");

    @LocalServerPort
    private int port;

    @Autowired
    private AccountOpeningCommands opening;

    @Autowired
    private MoneyMovementCommands movements;

    @Autowired
    private ForeignCurrencyDepositCommands foreignDeposits;

    @Autowired
    private GeneralLedgerQueries ledger;

    @Autowired
    private OutboxRelay relay;

    @Autowired
    private JdbcTemplate jdbc;

    private final HttpClient http = HttpClient.newHttpClient();

    @Test
    @DisplayName("Tras un ingreso y un cambio de divisa, el administrador ve en la web y en REST las mismas cifras del libro mayor")
    void theAdministratorSeesTheSameLedgerOnTheWebAndThroughTheApi() throws Exception {
        UUID account = opening.openAccount(ADMIN, OpenAccountCommand.of("Mary Somerville", "56565656P",
                "mary@example.com", new BigDecimal("100"), "ledger-mary")).id();
        movements.deposit(ADMIN, DepositCommand.of(account, new BigDecimal("50")));
        CurrencyQuoteSummary quote = foreignDeposits.quote(ADMIN,
                new QuoteDepositCommand(account, new BigDecimal("100"), "GBP"));
        foreignDeposits.deposit(ADMIN, new ConvertedDepositCommand(account, quote.id()));
        relayEventsOf(account);
        GeneralLedgerSummary summary = ledger.summary(ADMIN);

        HttpResponse<String> api = http.send(get("/api/bank/general-ledger")
                .header("Authorization", ApiTokens.bearer(http, base(), "admin", DddLabApplicationTests.PASSWORD))
                .build(), HttpResponse.BodyHandlers.ofString());
        String page = signedIn("admin").send(get("/bank/general-ledger?lang=en").build(),
                HttpResponse.BodyHandlers.ofString()).body();

        assertThat(summary.currencies()).extracting(row -> row.currency()).contains("EUR", "GBP");
        assertThat(summary.total().debits()).isEqualByComparingTo(summary.total().credits());
        assertThat(summary.total().fxIncome()).isGreaterThanOrEqualTo(new BigDecimal("0.58"));
        assertThat(api.statusCode()).isEqualTo(200);
        assertThat(api.body()).contains("\"ledgerCurrency\":\"EUR\"").contains("\"currency\":\"GBP\"")
                .contains("\"fxIncome\":" + summary.total().fxIncome().toPlainString())
                .contains("\"debits\":" + summary.total().debits().toPlainString())
                .contains("\"reconciled\":" + summary.total().reconciled());
        assertThat(page).contains(">General ledger</h1>").contains("GBP")
                .contains("Debits €" + String.format(java.util.Locale.UK, "%,.2f", summary.total().debits()));
    }

    @Test
    @DisplayName("Un cliente no ve el libro mayor: 403 en REST y la página 403 en la web")
    void aCustomerSeesTheLedgerNeitherOnTheWebNorThroughTheApi() throws Exception {
        HttpResponse<String> api = http.send(get("/api/bank/general-ledger").header("Authorization",
                        ApiTokens.bearer(http, base(), "ledger-customer", DddLabApplicationTests.PASSWORD)).build(),
                HttpResponse.BodyHandlers.ofString());
        HttpResponse<String> page = signedIn("ledger-customer").send(get("/bank/general-ledger").build(),
                HttpResponse.BodyHandlers.ofString());

        assertThat(api.statusCode()).isEqualTo(403);
        assertThat(api.body()).contains("error.forbidden.general-ledger");
        assertThat(page.statusCode()).isEqualTo(403);
    }

    private void relayEventsOf(UUID account) {
        for (int pass = 0; pass < 50 && pending(account) > 0; pass++) {
            relay.relayPending();
        }
        assertThat(pending(account)).isZero();
    }

    private int pending(UUID account) {
        return jdbc.queryForObject("select count(*) from domain_event_outbox where account_id = ?"
                + " and published_at is null and failed_at is null", Integer.class, account);
    }

    /** Un navegador con la sesión iniciada en el formulario de acceso. */
    private HttpClient signedIn(String username) throws Exception {
        HttpClient browser = HttpClient.newBuilder().cookieHandler(new CookieManager()).build();
        String form = browser.send(get("/login?form").build(), HttpResponse.BodyHandlers.ofString()).body();
        Matcher csrf = CSRF.matcher(form);
        assertThat(csrf.find()).isTrue();
        browser.send(HttpRequest.newBuilder(URI.create(base() + "/login"))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString("username=%s&password=%s&_csrf=%s"
                        .formatted(username, DddLabApplicationTests.PASSWORD, csrf.group(1))))
                .build(), HttpResponse.BodyHandlers.ofString());
        return browser;
    }

    private HttpRequest.Builder get(String path) {
        return HttpRequest.newBuilder(URI.create(base() + path)).GET();
    }

    private String base() {
        return "http://localhost:" + port;
    }
}
