package com.dawnrock.ddd;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import com.dawnrock.ddd.application.AccountDetails;
import com.dawnrock.ddd.application.AccountOpeningCommands;
import com.dawnrock.ddd.application.Caller;
import com.dawnrock.ddd.application.CheckingAccountQueries;
import com.dawnrock.ddd.application.OpenAccountCommand;
import com.dawnrock.ddd.application.TransactionSummary;
import com.dawnrock.ddd.support.ApiTokens;
import com.dawnrock.ddd.support.MutableClock;

/**
 * Ingreso en otra divisa de extremo a extremo (#257, T18): la API REST real, el servicio real, el proveedor simulado
 * (GBP → EUR a 1,17, margen 0,5 %) y un reloj que se puede adelantar para que caduque la cotización (R35).
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = {
        "app.security.users[0].username=admin",
        "app.security.users[0].password-hash=" + DddLabApplicationTests.DEMO_HASH,
        "app.security.users[0].role=ADMIN"})
class ForeignCurrencyDepositIntegrationTests {

    private static final Pattern QUOTE_ID = Pattern.compile("\"id\"\\s*:\\s*\"([0-9a-f-]{36})\"");

    @LocalServerPort
    private int port;

    @Autowired
    private AccountOpeningCommands opening;

    @Autowired
    private CheckingAccountQueries queries;

    @Autowired
    private MutableClock clock;

    private final HttpClient http = HttpClient.newHttpClient();

    @TestConfiguration
    static class AdjustableClock {

        /** Sustituye al reloj real de {@code DomainConfiguration} en todo el contexto. */
        @Bean
        @Primary
        MutableClock adjustableClock() {
            return new MutableClock();
        }
    }

    @Test
    @DisplayName("Se cotizan 100 GBP, se ingresan al tipo cotizado y el movimiento guarda el importe y el tipo de origen")
    void aQuotedDepositIsMadeAtTheQuotedRate() throws Exception {
        UUID accountId = openAccount("Ada Lovelace", "12345678Z", "ada");

        HttpResponse<String> quote = post(accountId, "currency-quotes", "{\"amount\": 100, \"currency\": \"GBP\"}");
        assertThat(quote.statusCode()).isEqualTo(201);
        assertThat(quote.body()).contains("\"convertedAmount\":116.42", "\"appliedRate\":1.16415");

        HttpResponse<String> deposit = post(accountId, "converted-deposits",
                "{\"quoteId\": \"" + quoteId(quote) + "\"}");

        assertThat(deposit.statusCode()).isEqualTo(201);
        assertThat(deposit.body()).contains("\"amount\":116.42", "\"currency\":\"EUR\"", "\"originalCurrency\":\"GBP\"");
        AccountDetails details = queries.findAccount(Caller.system(), accountId);
        assertThat(details.balance()).isEqualByComparingTo("216.42");
        TransactionSummary converted = details.transactions().getLast();
        assertThat(converted.conversion()).hasValueSatisfying(conversion -> {
            assertThat(conversion.originalAmount()).isEqualByComparingTo("100.00");
            assertThat(conversion.originalCurrency()).isEqualTo("GBP");
            assertThat(conversion.appliedRate()).isEqualByComparingTo("1.16415");
        });
    }

    @Test
    @DisplayName("Una cotización caducada se rechaza con 422 y no deja movimiento")
    void anExpiredQuoteIsRejected() throws Exception {
        UUID accountId = openAccount("Grace Hopper", "87654321X", "grace");
        HttpResponse<String> quote = post(accountId, "currency-quotes", "{\"amount\": 100, \"currency\": \"GBP\"}");

        clock.advance(Duration.ofSeconds(31));
        HttpResponse<String> deposit = post(accountId, "converted-deposits",
                "{\"quoteId\": \"" + quoteId(quote) + "\"}");

        assertThat(deposit.statusCode()).isEqualTo(422);
        assertThat(deposit.body()).contains("error.currency-quote.expired");
        AccountDetails details = queries.findAccount(Caller.system(), accountId);
        assertThat(details.balance()).isEqualByComparingTo("100.00");
        assertThat(details.transactions()).hasSize(1);
    }

    @Test
    @DisplayName("Dos aceptaciones simultáneas de la misma cotización: solo una ingresa, la otra recibe 422 (R36)")
    void twoSimultaneousAcceptsOfOneQuoteDepositOnlyOnce() throws Exception {
        UUID accountId = openAccount("Alan Turing", "11111111H", "alan");
        String body = "{\"quoteId\": \"" + quoteId(post(accountId, "currency-quotes",
                "{\"amount\": 100, \"currency\": \"GBP\"}")) + "\"}";

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            CountDownLatch start = new CountDownLatch(1);
            Callable<Integer> accept = () -> {
                start.await();
                return post(accountId, "converted-deposits", body).statusCode();
            };
            Future<Integer> first = pool.submit(accept);
            Future<Integer> second = pool.submit(accept);
            start.countDown();

            assertThat(List.of(first.get(30, TimeUnit.SECONDS), second.get(30, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(201, 422);
        } finally {
            pool.shutdownNow();
        }
        AccountDetails details = queries.findAccount(Caller.system(), accountId);
        assertThat(details.balance()).isEqualByComparingTo("216.42");
        assertThat(details.transactions()).hasSize(2);
    }

    private UUID openAccount(String holder, String taxId, String username) {
        return opening.openAccount(Caller.administrator("admin"), OpenAccountCommand.of(holder, taxId,
                username + "@example.com", new BigDecimal("100"), username)).id();
    }

    private HttpResponse<String> post(UUID accountId, String resource, String json) throws Exception {
        String base = "http://localhost:" + port;
        HttpRequest request = HttpRequest.newBuilder(URI.create(base + "/api/accounts/" + accountId + "/" + resource))
                .header("Authorization", ApiTokens.bearer(http, base, "admin", DddLabApplicationTests.PASSWORD))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json))
                .build();
        return http.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private static String quoteId(HttpResponse<String> quote) {
        Matcher matcher = QUOTE_ID.matcher(quote.body());
        assertThat(matcher.find()).as("id de la cotización en %s", quote.body()).isTrue();
        return matcher.group(1);
    }
}
