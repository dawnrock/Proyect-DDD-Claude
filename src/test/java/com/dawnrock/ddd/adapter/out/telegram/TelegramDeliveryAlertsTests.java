package com.dawnrock.ddd.adapter.out.telegram;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;

import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.sun.net.httpserver.HttpServer;

/** El aviso de eventos sin entregar (#298). El envío, con sus fallos, es el de {@link TelegramSecurityAlertsTests}. */
class TelegramDeliveryAlertsTests {

    private static final TelegramProperties CONFIGURED = new TelegramProperties("123456:SECRET-token_value", "-100123");

    @Test
    @DisplayName("Envía al chat cuántos eventos hay sin entregar y dónde revisarlos, y nada más")
    void sendsHowManyEventsAreUndeliveredAndWhereToReviewThem() throws Exception {
        BlockingQueue<String> received = new LinkedBlockingQueue<>();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            received.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            exchange.sendResponseHeaders(500, -1);
            exchange.close();
        });
        server.start();
        try {
            URI uri = URI.create("http://127.0.0.1:" + server.getAddress().getPort());

            assertThatNoException().isThrownBy(
                    () -> new TelegramDeliveryAlerts(new TelegramBot(CONFIGURED, uri)).undelivered(3));

            assertThat(URLDecoder.decode(received.poll(5, TimeUnit.SECONDS), StandardCharsets.UTF_8))
                    .isEqualTo("chat_id=-100123&text=⚠️ Eventos · 3 sin entregar tras agotar los intentos."
                            + " Revísalos en Libro mayor");
        } finally {
            server.stop(0);
        }
    }
}
