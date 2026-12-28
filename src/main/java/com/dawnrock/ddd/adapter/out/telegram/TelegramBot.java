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

import lombok.extern.slf4j.Slf4j;

/**
 * El bot que envía los avisos a un chat de Telegram con la Bot API (#232, ADR 0031), con el {@link HttpClient} del JDK:
 * sin dependencias nuevas. El envío es asíncrono y con un tiempo máximo, así que un Telegram lento nunca retrasa a quien
 * avisa, y un fallo nunca le llega: solo deja un aviso en el log con el estado HTTP o el tipo de la excepción. Nunca la
 * URL ni el mensaje de la excepción, porque la URL lleva el token del bot.
 *
 * <p>Sin {@link TelegramProperties#configured() configurar} no envía nada, como en los tests y en local.
 */
@Slf4j
@Component
@EnableConfigurationProperties(TelegramProperties.class)
class TelegramBot {

    private static final URI BOT_API = URI.create("https://api.telegram.org");
    private static final Duration TIMEOUT = Duration.ofSeconds(5);
    private static final int OK = 200;

    private final TelegramProperties properties;
    private final URI baseUri;
    private final HttpClient http;

    @Autowired
    TelegramBot(TelegramProperties properties) {
        this(properties, BOT_API);
    }

    /** @param baseUri raíz de la Bot API; los tests usan un servidor local */
    TelegramBot(TelegramProperties properties, URI baseUri) {
        this.properties = properties;
        this.baseUri = baseUri;
        this.http = HttpClient.newBuilder().connectTimeout(TIMEOUT).build();
    }

    /** Si hay bot y chat a los que enviar los avisos. */
    boolean configured() {
        return properties.configured();
    }

    /**
     * Envía el texto al chat, sin esperar la respuesta.
     *
     * @param kind qué aviso es, para el log si falla: «aviso de seguridad»
     * @param text el texto; nunca lleva datos de nadie
     */
    void send(String kind, String text) {
        if (!properties.configured()) {
            return;
        }
        String form = "chat_id=" + encode(properties.chatId()) + "&text=" + encode(text);
        HttpRequest request = HttpRequest.newBuilder(baseUri.resolve("/bot" + properties.botToken() + "/sendMessage"))
                .timeout(TIMEOUT)
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form))
                .build();
        try {
            http.sendAsync(request, HttpResponse.BodyHandlers.discarding()).whenComplete((response, failure) -> {
                if (failure != null) {
                    log.warn("No se pudo enviar el {} a Telegram: {}", kind, typeOf(failure));
                } else if (response.statusCode() != OK) {
                    log.warn("Telegram rechazó el {} con el estado {}", kind, response.statusCode());
                }
            });
        } catch (RuntimeException e) {
            log.warn("No se pudo enviar el {} a Telegram: {}", kind, typeOf(e));
        }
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
