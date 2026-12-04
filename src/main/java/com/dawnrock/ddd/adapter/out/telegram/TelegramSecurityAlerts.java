package com.dawnrock.ddd.adapter.out.telegram;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;

import com.dawnrock.ddd.application.SecurityAlerts;

import lombok.extern.slf4j.Slf4j;

/**
 * Envía los avisos de seguridad a un chat de Telegram con la Bot API (#232, ADR 0031), con el {@link HttpClient} del
 * JDK: sin dependencias nuevas. El envío es asíncrono y con un tiempo máximo, así que un Telegram lento nunca retrasa
 * un inicio de sesión, y un fallo nunca llega al llamador: solo deja un aviso en el log con el estado HTTP o el tipo de
 * la excepción. Nunca la URL ni el mensaje de la excepción, porque la URL lleva el token del bot.
 *
 * <p>Sin {@link TelegramProperties#configured() configurar} no envía nada, como en los tests y en local.
 */
@Slf4j
@Component
@EnableConfigurationProperties(TelegramProperties.class)
class TelegramSecurityAlerts implements SecurityAlerts {

    private static final URI BOT_API = URI.create("https://api.telegram.org");
    private static final Duration TIMEOUT = Duration.ofSeconds(5);
    private static final int OK = 200;

    private final TelegramProperties properties;
    private final URI baseUri;
    private final HttpClient http;

    @Autowired
    TelegramSecurityAlerts(TelegramProperties properties) {
        this(properties, BOT_API);
    }

    /** @param baseUri raíz de la Bot API; los tests usan un servidor local */
    TelegramSecurityAlerts(TelegramProperties properties, URI baseUri) {
        this.properties = properties;
        this.baseUri = baseUri;
        this.http = HttpClient.newBuilder().connectTimeout(TIMEOUT).build();
    }

    /** Si hay bot y chat a los que enviar los avisos. */
    boolean configured() {
        return properties.configured();
    }

    @Override
    public void alert(String eventType, int count, Duration window) {
        if (!properties.configured()) {
            return;
        }
        String form = "chat_id=" + encode(properties.chatId()) + "&text=" + encode(text(eventType, count, window));
        HttpRequest request = HttpRequest.newBuilder(baseUri.resolve("/bot" + properties.botToken() + "/sendMessage"))
                .timeout(TIMEOUT)
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form))
                .build();
        try {
            http.sendAsync(request, HttpResponse.BodyHandlers.discarding()).whenComplete((response, failure) -> {
                if (failure != null) {
                    log.warn("No se pudo enviar el aviso de seguridad a Telegram: {}", typeOf(failure));
                } else if (response.statusCode() != OK) {
                    log.warn("Telegram rechazó el aviso de seguridad con el estado {}", response.statusCode());
                }
            });
        } catch (RuntimeException e) {
            log.warn("No se pudo enviar el aviso de seguridad a Telegram: {}", typeOf(e));
        }
    }

    /** El texto del aviso: con prefijo, porque el chat también recibe los avisos del CI. Sin datos de nadie. */
    static String text(String eventType, int count, Duration window) {
        String span = window.toSecondsPart() == 0 ? window.toMinutes() + " min" : window.toSeconds() + " s";
        return "🚨 Seguridad · %s se ha repetido %d veces en %s".formatted(eventType, count, span);
    }

    /** La causa real de un fallo asíncrono, que llega envuelta en una {@code CompletionException}. */
    private static String typeOf(Throwable failure) {
        Throwable cause = failure.getCause() != null ? failure.getCause() : failure;
        return cause.getClass().getSimpleName();
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
