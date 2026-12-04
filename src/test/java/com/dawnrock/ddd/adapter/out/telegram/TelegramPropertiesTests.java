package com.dawnrock.ddd.adapter.out.telegram;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** La configuración del bot de Telegram para los avisos de seguridad (#232, ADR 0031). */
class TelegramPropertiesTests {

    private static final String TOKEN = "123456:ABC-def_GHI";

    @Test
    @DisplayName("Sin token ni chat el aviso por Telegram queda sin configurar")
    void withoutTokenNorChatTheAlertsAreNotConfigured() {
        assertThat(new TelegramProperties(null, null).configured()).isFalse();
        assertThat(new TelegramProperties(" ", "").configured()).isFalse();
    }

    @Test
    @DisplayName("Con token y chat el aviso por Telegram queda configurado")
    void withTokenAndChatTheAlertsAreConfigured() {
        TelegramProperties properties = new TelegramProperties(TOKEN, "-100123");

        assertThat(properties.configured()).isTrue();
        assertThat(properties.botToken()).isEqualTo(TOKEN);
        assertThat(properties.chatId()).isEqualTo("-100123");
    }

    @Test
    @DisplayName("Solo el token o solo el chat impiden arrancar")
    void onlyOneOfTheTwoFailsTheStart() {
        assertThatIllegalStateException().isThrownBy(() -> new TelegramProperties(TOKEN, ""))
                .withMessageNotContaining(TOKEN);
        assertThatIllegalStateException().isThrownBy(() -> new TelegramProperties(null, "-100123"));
    }

    @Test
    @DisplayName("Un token mal formado impide arrancar y el error no lo muestra")
    void aMalformedTokenFailsTheStartWithoutShowingIt() {
        String malformed = "no es un token/../";

        assertThatIllegalStateException().isThrownBy(() -> new TelegramProperties(malformed, "-100123"))
                .withMessageNotContaining(malformed);
    }

    @Test
    @DisplayName("Su texto nunca muestra el token del bot, por si alguien registra la configuración")
    void itsTextNeverShowsTheBotToken() {
        String text = new TelegramProperties(TOKEN, "-100123").toString();

        assertThat(text).doesNotContain(TOKEN).doesNotContain("ABC-def_GHI").contains("-100123");
    }
}
