package com.dawnrock.ddd;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.util.Currency;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;

import com.dawnrock.ddd.adapter.out.event.OutboxRelay;
import com.dawnrock.ddd.application.AccountOpeningCommands;
import com.dawnrock.ddd.application.Caller;
import com.dawnrock.ddd.application.ConvertedDepositCommand;
import com.dawnrock.ddd.application.CurrencyLedgerTotals;
import com.dawnrock.ddd.application.ForeignCurrencyDepositCommands;
import com.dawnrock.ddd.application.GeneralLedgerQueries;
import com.dawnrock.ddd.application.LedgerTotals;
import com.dawnrock.ddd.application.OpenAccountCommand;
import com.dawnrock.ddd.application.QuoteDepositCommand;
import com.dawnrock.ddd.domain.model.ExchangeRate;
import com.dawnrock.ddd.domain.model.ExchangeRateProvider;
import com.dawnrock.ddd.support.ApiTokens;
import com.dawnrock.ddd.support.BrowserSessions;

/**
 * La revalorización de la posición en divisa de extremo a extremo por los dos lados (#261, T11), con el servicio real, la
 * base de datos y un proveedor de tipos que el test cambia: se cambian 100 GBP a 1,17; el tipo sube a 1,19 y el
 * administrador revaloriza en la web (ganancia); una segunda pasada por REST con el mismo tipo no asienta nada (R46); el
 * tipo baja a 1,16 con otra fecha y la pasada por REST asienta una pérdida (R45). El libro sigue cuadrado y los
 * depósitos de clientes no se mueven (R42). Un cliente no puede por ninguno de los dos lados (R41).
 *
 * <p>La base de datos en memoria es compartida con otros tests, que pueden haber dejado más libras en la posición: las
 * cifras se calculan con el saldo en divisa que haya, y las fechas de los tipos son propias de este test.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = {
        "app.events.outbox.relay-interval=1h",
        "app.general-ledger.revaluation-cron=-",
        "app.security.users[0].username=admin",
        "app.security.users[0].password-hash=" + DddLabApplicationTests.DEMO_HASH,
        "app.security.users[0].role=ADMIN",
        "app.security.users[1].username=revaluation-customer",
        "app.security.users[1].password-hash=" + DddLabApplicationTests.DEMO_HASH,
        "app.security.users[1].role=USER"})
class FxRevaluationEndToEndTests {

    private static final Caller ADMIN = Caller.administrator("admin");
    private static final Currency GBP = Currency.getInstance("GBP");
    private static final Currency EUR = Currency.getInstance("EUR");

    /** El tipo GBP → EUR que da el proveedor del test; vacío, el par no se publica. */
    private static final AtomicReference<Optional<ExchangeRate>> GBP_RATE = new AtomicReference<>(Optional.empty());

    @LocalServerPort
    private int port;

    @Autowired
    private AccountOpeningCommands opening;

    @Autowired
    private ForeignCurrencyDepositCommands foreignDeposits;

    @Autowired
    private GeneralLedgerQueries ledger;

    @Autowired
    private OutboxRelay relay;

    @Autowired
    private JdbcTemplate jdbc;

    private final HttpClient http = HttpClient.newHttpClient();

    @TestConfiguration
    static class AdjustableRates {

        /** Sustituye al proveedor simulado: solo publica GBP → EUR, al tipo que fije el test. */
        @Bean
        @Primary
        ExchangeRateProvider adjustableRates() {
            return (from, to) -> GBP.equals(from) && EUR.equals(to) ? GBP_RATE.get() : Optional.empty();
        }
    }

    @Test
    @DisplayName("El tipo sube y el administrador revaloriza en la web, la misma pasada por REST no asienta nada y el tipo baja con otra fecha: ganancia y después pérdida, con el libro cuadrado")
    void aRiseRevaluedOnTheWebThenTheSameRateAndAFallThroughTheApi() throws Exception {
        rateIs("1.17", LocalDate.of(2031, 3, 3));
        exchangeHundredPounds();
        CurrencyLedgerTotals start = pounds();
        LedgerTotals before = ledger.summary(ADMIN).total();

        rateIs("1.19", LocalDate.of(2031, 3, 4));
        HttpResponse<String> web = revalueOnTheWeb("admin");
        CurrencyLedgerTotals afterRise = pounds();
        LedgerTotals risen = ledger.summary(ADMIN).total();
        HttpResponse<String> sameRate = revalueThroughTheApi("admin");
        CurrencyLedgerTotals afterSameRate = pounds();

        rateIs("1.16", LocalDate.of(2031, 3, 5));
        HttpResponse<String> fall = revalueThroughTheApi("admin");
        CurrencyLedgerTotals afterFall = pounds();
        LedgerTotals fallen = ledger.summary(ADMIN).total();

        BigDecimal held = start.amountIn().subtract(start.amountOut());
        BigDecimal gain = valueAt(held, "1.19").subtract(start.ledgerValue());
        BigDecimal loss = valueAt(held, "1.19").subtract(valueAt(held, "1.16"));
        assertThat(held).isGreaterThanOrEqualTo(new BigDecimal("100"));
        assertThat(gain).isPositive();
        assertThat(web.statusCode()).isEqualTo(302);
        assertThat(afterRise.ledgerValue()).isEqualByComparingTo(valueAt(held, "1.19"));
        assertThat(afterRise.lastRevaluationRate()).hasValueSatisfying(rate -> assertThat(rate).isEqualByComparingTo("1.19"));
        assertThat(afterRise.lastRevaluationDate()).contains(LocalDate.of(2031, 3, 4));
        assertThat(risen.unrealizedFxGains()).isEqualByComparingTo(before.unrealizedFxGains().add(gain));
        assertThat(sameRate.statusCode()).isEqualTo(200);
        assertThat(sameRate.body()).contains("\"currency\":\"GBP\"").contains("\"status\":\"ALREADY_REVALUED\"");
        assertThat(afterSameRate.ledgerValue()).isEqualByComparingTo(afterRise.ledgerValue());
        assertThat(afterSameRate.operations()).isEqualTo(afterRise.operations());
        assertThat(fall.statusCode()).isEqualTo(200);
        assertThat(fall.body()).contains("\"status\":\"BOOKED\"").contains("\"difference\":-" + loss.toPlainString());
        assertThat(afterFall.ledgerValue()).isEqualByComparingTo(valueAt(held, "1.16"));
        assertThat(afterFall.lastRevaluationDate()).contains(LocalDate.of(2031, 3, 5));
        assertThat(fallen.unrealizedFxLosses()).isEqualByComparingTo(risen.unrealizedFxLosses().add(loss));
        assertThat(fallen.customerDeposits()).isEqualByComparingTo(before.customerDeposits());
        assertThat(fallen.debits()).isEqualByComparingTo(fallen.credits());
    }

    @Test
    @DisplayName("Un cliente no puede revalorizar: 403 en REST y la página 403 en la web")
    void aCustomerCanRevalueNeitherOnTheWebNorThroughTheApi() throws Exception {
        assertThat(revalueThroughTheApi("revaluation-customer").statusCode()).isEqualTo(403);
        assertThat(revalueOnTheWeb("revaluation-customer").statusCode()).isEqualTo(403);
    }

    private static void rateIs(String rate, LocalDate date) {
        GBP_RATE.set(Optional.of(new ExchangeRate(GBP, EUR, new BigDecimal(rate), date)));
    }

    private static BigDecimal valueAt(BigDecimal pounds, String rate) {
        return pounds.multiply(new BigDecimal(rate)).setScale(2, RoundingMode.HALF_UP);
    }

    /** Un cliente ingresa 100 GBP cotizadas y el libro asienta el cambio (se entregan sus eventos). */
    private void exchangeHundredPounds() {
        UUID account = opening.openAccount(ADMIN, OpenAccountCommand.of("Ada Lovelace", "71717171C",
                "revaluation-ada@example.com", new BigDecimal("100"), "revaluation-ada")).id();
        foreignDeposits.deposit(ADMIN, new ConvertedDepositCommand(account, foreignDeposits.quote(ADMIN,
                new QuoteDepositCommand(account, new BigDecimal("100"), "GBP")).id()));
        for (int pass = 0; pass < 50 && pending(account) > 0; pass++) {
            relay.relayPending();
        }
        assertThat(pending(account)).isZero();
    }

    private int pending(UUID account) {
        return jdbc.queryForObject("select count(*) from domain_event_outbox where account_id = ?"
                + " and published_at is null and failed_at is null", Integer.class, account);
    }

    private CurrencyLedgerTotals pounds() {
        return ledger.summary(ADMIN).currencies().stream()
                .filter(row -> row.currency().equals("GBP")).findFirst().orElseThrow();
    }

    private HttpResponse<String> revalueThroughTheApi(String username) throws Exception {
        return http.send(HttpRequest.newBuilder(URI.create(base() + "/api/bank/general-ledger/revaluations"))
                .header("Authorization", ApiTokens.bearer(http, base(), username, DddLabApplicationTests.PASSWORD))
                .POST(HttpRequest.BodyPublishers.noBody())
                .build(), HttpResponse.BodyHandlers.ofString());
    }

    /** Pulsa «Revalorizar ahora» con el token CSRF de la página de inicio de la sesión. */
    private HttpResponse<String> revalueOnTheWeb(String username) throws Exception {
        HttpClient browser = BrowserSessions.signedIn(base(), username, DddLabApplicationTests.PASSWORD);
        String csrf = BrowserSessions.csrfToken(browser, base(), "/");
        return browser.send(HttpRequest.newBuilder(URI.create(base() + "/bank/general-ledger/revaluations"))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString("_csrf=" + csrf))
                .build(), HttpResponse.BodyHandlers.ofString());
    }

    private String base() {
        return "http://localhost:" + port;
    }
}
