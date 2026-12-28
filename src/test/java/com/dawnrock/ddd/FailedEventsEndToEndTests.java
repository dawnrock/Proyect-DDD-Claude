package com.dawnrock.ddd;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import com.dawnrock.ddd.adapter.out.event.OutboxRelay;
import com.dawnrock.ddd.application.AccountOpeningCommands;
import com.dawnrock.ddd.application.Caller;
import com.dawnrock.ddd.application.DeliveryAlerts;
import com.dawnrock.ddd.application.DepositCommand;
import com.dawnrock.ddd.application.MoneyMovementCommands;
import com.dawnrock.ddd.application.OpenAccountCommand;
import com.dawnrock.ddd.domain.model.MoneyDeposited;
import com.dawnrock.ddd.support.BrowserSessions;
import com.dawnrock.ddd.support.MutableClock;

/**
 * Eventos sin entregar de extremo a extremo (#298): un consumidor caído deja el libro mayor sin cuadrar, el administrador
 * lo ve y lo reintenta en la web, y vuelve a cuadrar. Base de datos propia, porque mira la conciliación de todo el banco.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = {
        "spring.datasource.url=jdbc:h2:mem:failed-events;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;"
                + "DEFAULT_NULL_ORDERING=HIGH;DB_CLOSE_DELAY=-1",
        "app.events.outbox.relay-interval=1h",
        "app.security.users[0].username=admin",
        "app.security.users[0].password-hash=" + DddLabApplicationTests.DEMO_HASH,
        "app.security.users[0].role=ADMIN"})
@Import(FailedEventsEndToEndTests.BrokenConsumer.class)
class FailedEventsEndToEndTests {

    private static final Caller ADMIN = Caller.administrator("admin");
    private static final int ATTEMPTS = 5;

    @LocalServerPort
    private int port;

    @Autowired
    private AccountOpeningCommands opening;

    @Autowired
    private MoneyMovementCommands movements;

    @Autowired
    private OutboxRelay relay;

    @Autowired
    private MutableClock clock;

    @Autowired
    private BrokenConsumer consumer;

    @Autowired
    private JdbcTemplate jdbc;

    @MockitoBean
    private DeliveryAlerts alerts;

    @Test
    @DisplayName("Un ingreso que no llega al libro mayor avisa una vez, y al reintentarlo en la web el libro cuadra con un solo asiento")
    void aDepositThatNeverReachedTheLedgerIsRetriedOnTheWebAndTheBooksMatchAgain() throws Exception {
        UUID account = opening.openAccount(ADMIN, OpenAccountCommand.of("Ada Lovelace", "12345678Z",
                "ada@example.com", new BigDecimal("100"), "failed-ada")).id();
        relay.relayPending();
        int entriesBefore = journalEntries();

        consumer.broken = true;
        movements.deposit(ADMIN, DepositCommand.of(account, new BigDecimal("25")));
        failedAttempts(ATTEMPTS - 1);
        verify(alerts, never()).undelivered(anyLong());
        relay.relayPending();
        verify(alerts).undelivered(1);

        HttpClient browser = BrowserSessions.signedIn(base(), "admin", DddLabApplicationTests.PASSWORD);
        assertThat(ledgerPage(browser)).contains("Pendiente de conciliar").contains("Eventos sin entregar</h2>")
                .contains("<td>Ingreso</td>").contains("Sin más intentos</td>");
        assertThat(journalEntries()).isEqualTo(entriesBefore);

        consumer.broken = false;
        assertThat(retry(browser)).contains("Eventos que se volverán a entregar en unos segundos: 1");
        relay.relayPending();

        assertThat(ledgerPage(browser)).contains("Cuadran").doesNotContain("Pendiente de conciliar")
                .doesNotContain("Eventos sin entregar</h2>");
        assertThat(journalEntries()).isEqualTo(entriesBefore + 1);
    }

    /** Un intento por pasada, esperando siempre algo más que la mayor espera entre dos (30 min). */
    private void failedAttempts(int attempts) {
        for (int attempt = 0; attempt < attempts; attempt++) {
            relay.relayPending();
            clock.advance(Duration.ofMinutes(31));
        }
    }

    private int journalEntries() {
        return jdbc.queryForObject("select count(*) from journal_entry", Integer.class);
    }

    private String ledgerPage(HttpClient browser) throws Exception {
        return browser.send(HttpRequest.newBuilder(URI.create(base() + "/bank/general-ledger")).GET().build(),
                HttpResponse.BodyHandlers.ofString()).body();
    }

    /** Pulsa «Reintentar todos» y devuelve la página a la que lleva. */
    private String retry(HttpClient browser) throws Exception {
        String token = BrowserSessions.csrfToken(browser, base(), "/bank/general-ledger");
        HttpResponse<Void> answer = browser.send(HttpRequest.newBuilder(
                        URI.create(base() + "/bank/general-ledger/failed-events/retry"))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString("_csrf=" + token))
                .build(), HttpResponse.BodyHandlers.discarding());
        assertThat(answer.statusCode()).isEqualTo(302);
        return ledgerPage(browser);
    }

    private String base() {
        return "http://localhost:" + port;
    }

    /** Un consumidor de los ingresos que falla mientras está roto: deshace también lo que asentó el libro mayor. */
    @TestConfiguration
    static class BrokenConsumer {

        private volatile boolean broken;

        @EventListener
        void on(MoneyDeposited event) {
            if (broken) {
                throw new IllegalStateException("el consumidor no está disponible");
            }
        }

        @Bean
        @Primary
        MutableClock mutableClock() {
            return new MutableClock();
        }
    }
}
