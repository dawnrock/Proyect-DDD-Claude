package com.dawnrock.ddd.adapter.out.telegram;

import java.util.Objects;
import java.util.regex.Pattern;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * El bot de Telegram que recibe los avisos de seguridad ({@code app.security.alerts.telegram.*}, #232, ADR 0031). Sin
 * ninguno de los dos valores no se envía nada, como en los tests y en local; con solo uno, o con un token mal formado,
 * la aplicación no arranca, igual que con Auth0. Los errores nunca muestran el token: va en la URL de la Bot API.
 *
 * @param botToken token que da @BotFather ({@code APP_ALERTS_TELEGRAM_BOT_TOKEN})
 * @param chatId   chat al que se envían los avisos ({@code APP_ALERTS_TELEGRAM_CHAT_ID})
 */
@ConfigurationProperties(prefix = "app.security.alerts.telegram")
record TelegramProperties(String botToken, String chatId) {

    private static final Pattern TOKEN = Pattern.compile("\\d+:[A-Za-z0-9_-]+");

    TelegramProperties {
        botToken = Objects.requireNonNullElse(botToken, "").strip();
        chatId = Objects.requireNonNullElse(chatId, "").strip();
        if (botToken.isEmpty() != chatId.isEmpty()) {
            throw new IllegalStateException("Los avisos por Telegram necesitan el token del bot y el chat: falta uno de "
                    + "los dos (APP_ALERTS_TELEGRAM_BOT_TOKEN, APP_ALERTS_TELEGRAM_CHAT_ID)");
        }
        if (!botToken.isEmpty() && !TOKEN.matcher(botToken).matches()) {
            throw new IllegalStateException("El token del bot de Telegram no tiene el formato <número>:<clave>");
        }
    }

    /** Si hay bot y chat: sin ellos no se envía ningún aviso. */
    boolean configured() {
        return !botToken.isEmpty();
    }

    /** Sin el token: el {@code toString()} de un record lo mostraría si alguien registrara la configuración. */
    @Override
    public String toString() {
        return "TelegramProperties[botToken=" + (botToken.isEmpty() ? "" : "***") + ", chatId=" + chatId + "]";
    }
}
