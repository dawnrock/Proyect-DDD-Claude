package com.dawnrock.ddd.adapter.out.exchangerate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.util.Currency;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.dawnrock.ddd.domain.model.ExchangeRate;
import com.dawnrock.ddd.domain.model.ExchangeRateProvider;
import com.dawnrock.ddd.domain.model.ExchangeRateUnavailableException;
import com.sun.net.httpserver.HttpServer;

/**
 * El adaptador de Frankfurter (#257) contra un servidor HTTP local que hace de proveedor: ningún test llama a Internet.
 */
class FrankfurterExchangeRateProviderTests {

    private static final Currency POUND = Currency.getInstance("GBP");
    private static final Currency EURO = Currency.getInstance("EUR");
    private static final String POUND_RATE = "{\"amount\":1.0,\"base\":\"GBP\",\"date\":\"2026-12-04\","
            + "\"rates\":{\"EUR\":1.17}}";

    private final BlockingQueue<String> requests = new LinkedBlockingQueue<>();
    private HttpServer server;
    private volatile int status = 200;
    private volatile String body = POUND_RATE;
    private volatile long delayMillis;

    @BeforeEach
    void startProvider() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            requests.add(exchange.getRequestMethod() + " " + exchange.getRequestURI());
            try {
                Thread.sleep(delayMillis);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
            if (bytes.length > 0) {
                exchange.getResponseBody().write(bytes);
            }
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stopProvider() {
        server.stop(0);
    }

    private ExchangeRateProvider provider(String basePath, Duration timeout) {
        URI base = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + basePath);
        return new FrankfurterExchangeRateProvider(new ExchangeRateProperties(base, timeout));
    }

    private ExchangeRateProvider provider() {
        return provider("/v1", Duration.ofSeconds(5));
    }

    @Test
    @DisplayName("Lee el tipo y su fecha de la respuesta del proveedor")
    void itReadsTheRateAndItsDateFromTheProviderResponse() {
        ExchangeRate rate = provider().currentRate(POUND, EURO).orElseThrow();

        assertThat(rate).isEqualTo(new ExchangeRate(POUND, EURO, new BigDecimal("1.17"),
                LocalDate.of(2026, 12, 4)));
    }

    @Test
    @DisplayName("Pide el último tipo de la divisa de origen a la de destino con un GET")
    void itAsksForTheLatestRateOfTheSourceCurrencyInTheTargetCurrencyWithAGet() throws InterruptedException {
        provider().currentRate(POUND, EURO);

        assertThat(requests.poll(1, TimeUnit.SECONDS)).isEqualTo("GET /v1/latest?base=GBP&symbols=EUR");
    }

    @Test
    @DisplayName("Una dirección base con barra final no duplica la barra")
    void aBaseAddressWithATrailingSlashDoesNotDuplicateIt() throws InterruptedException {
        provider("/v1/", Duration.ofSeconds(5)).currentRate(POUND, EURO);

        assertThat(requests.poll(1, TimeUnit.SECONDS)).isEqualTo("GET /v1/latest?base=GBP&symbols=EUR");
    }

    @Test
    @DisplayName("Conserva todos los decimales del tipo")
    void itKeepsAllTheDecimalsOfTheRate() {
        body = "{\"base\":\"GBP\",\"date\":\"2026-12-04\",\"rates\":{\"EUR\":1.17123456}}";

        assertThat(provider().currentRate(POUND, EURO).orElseThrow().rate()).isEqualByComparingTo("1.17123456");
    }

    @ParameterizedTest
    @ValueSource(ints = {404, 422})
    @DisplayName("Un par que el proveedor no conoce (404 o 422) no se publica")
    void aPairTheProviderDoesNotKnowIsNotPublished(int unknownStatus) {
        status = unknownStatus;
        body = "{\"message\":\"not found\"}";

        assertThat(provider().currentRate(POUND, EURO)).isEmpty();
    }

    @Test
    @DisplayName("Una respuesta sin la divisa pedida no se publica")
    void aResponseWithoutTheRequestedCurrencyIsNotPublished() {
        body = "{\"base\":\"GBP\",\"date\":\"2026-12-04\",\"rates\":{}}";

        assertThat(provider().currentRate(POUND, EURO)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(ints = {500, 502, 503, 429, 400, 401})
    @DisplayName("Un error del servicio o un estado inesperado es ExchangeRateUnavailableException")
    void aServiceErrorOrAnUnexpectedStatusIsExchangeRateUnavailable(int errorStatus) {
        status = errorStatus;
        body = "";

        assertThatExceptionOfType(ExchangeRateUnavailableException.class)
                .isThrownBy(() -> provider().currentRate(POUND, EURO))
                .withMessageContaining(String.valueOf(errorStatus));
    }

    @Test
    @DisplayName("Si el proveedor tarda más que la espera máxima es ExchangeRateUnavailableException")
    void aProviderSlowerThanTheTimeoutIsExchangeRateUnavailable() {
        delayMillis = 1500;
        ExchangeRateProvider slow = provider("/v1", Duration.ofMillis(200));

        assertThatExceptionOfType(ExchangeRateUnavailableException.class)
                .isThrownBy(() -> slow.currentRate(POUND, EURO))
                .withMessageContaining("tiempo de espera");
    }

    @Test
    @DisplayName("Una conexión rechazada es ExchangeRateUnavailableException")
    void aRefusedConnectionIsExchangeRateUnavailable() throws IOException {
        URI closed;
        try (ServerSocket socket = new ServerSocket(0)) {
            closed = URI.create("http://127.0.0.1:" + socket.getLocalPort() + "/v1");
        }
        ExchangeRateProvider unreachable =
                new FrankfurterExchangeRateProvider(new ExchangeRateProperties(closed, Duration.ofSeconds(2)));

        assertThatExceptionOfType(ExchangeRateUnavailableException.class)
                .isThrownBy(() -> unreachable.currentRate(POUND, EURO));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "no es json",
            "{\"rates\":{\"EUR\":1.17}}",
            "{\"date\":\"2026-12-04\",\"rates\":{\"EUR\":\"mucho\"}}",
            "{\"date\":\"ayer\",\"rates\":{\"EUR\":1.17}}",
            "{\"date\":\"2026-12-04\",\"rates\":{\"EUR\":0}}",
            "{\"date\":\"2026-12-04\",\"rates\":{\"EUR\":-1.17}}",
            "{\"date\":\"2026-12-04\"}"})
    @DisplayName("Una respuesta manipulada o malformada, o con un tipo que no es positivo, no es un tipo de cambio")
    void aTamperedOrMalformedResponseOrANonPositiveRateIsNotAnExchangeRate(String tampered) {
        body = tampered;

        assertThatExceptionOfType(ExchangeRateUnavailableException.class)
                .isThrownBy(() -> provider().currentRate(POUND, EURO))
                .withMessageContaining("respuesta no válida");
    }

    @Test
    @DisplayName("Un tipo con la misma divisa de origen y de destino no se pregunta al proveedor")
    void theSameSourceAndTargetCurrencyIsNotAskedToTheProvider() {
        assertThat(provider().currentRate(EURO, EURO)).isEmpty();
        assertThat(requests).isEmpty();
    }
}
