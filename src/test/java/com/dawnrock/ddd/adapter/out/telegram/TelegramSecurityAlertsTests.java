package com.dawnrock.ddd.adapter.out.telegram;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import com.sun.net.httpserver.HttpServer;

/**
 * El adaptador que envía los avisos de seguridad a Telegram (#232, ADR 0031), contra un servidor HTTP local que hace de
 * Bot API: envía el chat y el texto, y un fallo nunca llega al llamador ni deja el token en el log.
 */
@ExtendWith(OutputCaptureExtension.class)
class TelegramSecurityAlertsTests {

    private static final String TOKEN = "123456:SECRET-token_value";
    private static final String CHAT = "-100123";
    private static final long WAIT_SECONDS = 5;

    private final BlockingQueue<String> received = new LinkedBlockingQueue<>();
    private HttpServer server;
    private volatile int status = 200;

    @BeforeEach
    void startTelegram() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            received.add(exchange.getRequestURI().getPath() + "?" + URLDecoder.decode(body, StandardCharsets.UTF_8));
            exchange.sendResponseHeaders(status, -1);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stopTelegram() {
        server.stop(0);
    }

    private TelegramSecurityAlerts alerts(TelegramProperties properties, URI baseUri) {
        return new TelegramSecurityAlerts(new TelegramBot(properties, baseUri));
    }

    private URI serverUri() {
        return URI.create("http://127.0.0.1:" + server.getAddress().getPort());
    }

    @Test
    @DisplayName("Envía el aviso al chat por la Bot API con el tipo, las veces y la ventana")
    void sendsTheAlertToTheChatThroughTheBotApi() throws InterruptedException {
        alerts(new TelegramProperties(TOKEN, CHAT), serverUri()).alert("LOGIN_LOCKED", 10, Duration.ofMinutes(10));

        String request = received.poll(WAIT_SECONDS, TimeUnit.SECONDS);
        assertThat(request)
                .startsWith("/bot" + TOKEN + "/sendMessage?")
                .contains("chat_id=" + CHAT)
                .contains("LOGIN_LOCKED")
                .contains("10")
                .contains("Seguridad");
    }

    @Test
    @DisplayName("Una respuesta de error de Telegram no lanza nada ni deja el token en el log")
    void anErrorResponseNeitherThrowsNorLogsTheToken(CapturedOutput output) throws InterruptedException {
        status = 500;
        TelegramSecurityAlerts alerts = alerts(new TelegramProperties(TOKEN, CHAT), serverUri());

        assertThatNoException().isThrownBy(() -> alerts.alert("LOGIN_LOCKED", 10, Duration.ofMinutes(10)));

        assertThat(received.poll(WAIT_SECONDS, TimeUnit.SECONDS)).isNotNull();
        waitForLog(output, "500");
        assertThat(output.getAll()).contains("500").doesNotContain(TOKEN).doesNotContain("SECRET");
    }

    @Test
    @DisplayName("Una conexión rechazada no lanza nada ni deja el token en el log")
    void aRefusedConnectionNeitherThrowsNorLogsTheToken(CapturedOutput output) throws IOException {
        URI closed;
        try (ServerSocket socket = new ServerSocket(0)) {
            closed = URI.create("http://127.0.0.1:" + socket.getLocalPort());
        }
        TelegramSecurityAlerts alerts = alerts(new TelegramProperties(TOKEN, CHAT), closed);

        assertThatNoException().isThrownBy(() -> alerts.alert("LOGIN_LOCKED", 10, Duration.ofMinutes(10)));

        waitForLog(output, "Telegram");
        assertThat(output.getAll()).doesNotContain(TOKEN).doesNotContain("SECRET");
    }

    @Test
    @DisplayName("Sin configurar no envía nada")
    void withoutConfigurationSendsNothing() throws InterruptedException {
        TelegramBot bot = new TelegramBot(new TelegramProperties(null, null), serverUri());

        new TelegramSecurityAlerts(bot).alert("LOGIN_LOCKED", 10, Duration.ofMinutes(10));

        assertThat(bot.configured()).isFalse();
        assertThat(received.poll(1, TimeUnit.SECONDS)).isNull();
    }

    /** El envío es asíncrono: espera a que el aviso del fallo llegue al log. */
    private static void waitForLog(CapturedOutput output, String text) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(WAIT_SECONDS);
        while (!output.getAll().contains("aviso de seguridad") && System.nanoTime() < deadline) {
            Thread.onSpinWait();
        }
        assertThat(output.getAll()).contains("aviso de seguridad").contains(text);
    }
}
