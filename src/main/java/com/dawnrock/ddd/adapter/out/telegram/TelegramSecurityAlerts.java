package com.dawnrock.ddd.adapter.out.telegram;

import java.time.Duration;

import org.springframework.stereotype.Component;

import com.dawnrock.ddd.application.SecurityAlerts;

import lombok.RequiredArgsConstructor;

/** Los avisos de seguridad (#232, ADR 0031), por {@link TelegramBot}: ni bloquean ni lanzan excepciones. */
@Component
@RequiredArgsConstructor
class TelegramSecurityAlerts implements SecurityAlerts {

    private final TelegramBot bot;

    @Override
    public void alert(String eventType, int count, Duration window) {
        bot.send("aviso de seguridad", text(eventType, count, window));
    }

    /** El texto del aviso: con prefijo, porque el chat también recibe los avisos del CI. Sin datos de nadie. */
    static String text(String eventType, int count, Duration window) {
        String span = window.toSecondsPart() == 0 ? window.toMinutes() + " min" : window.toSeconds() + " s";
        return "🚨 Seguridad · %s se ha repetido %d veces en %s".formatted(eventType, count, span);
    }
}
