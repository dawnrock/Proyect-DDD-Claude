package com.dawnrock.ddd.adapter.out.telegram;

import org.springframework.stereotype.Component;

import com.dawnrock.ddd.application.DeliveryAlerts;

import lombok.RequiredArgsConstructor;

/** Los avisos de eventos sin entregar (#298), por {@link TelegramBot}: ni bloquean ni lanzan excepciones. */
@Component
@RequiredArgsConstructor
class TelegramDeliveryAlerts implements DeliveryAlerts {

    private final TelegramBot bot;

    @Override
    public void undelivered(long failed) {
        bot.send("aviso de eventos sin entregar", text(failed));
    }

    /** El texto del aviso: con prefijo, porque el chat recibe otros avisos. Solo el número, sin cuentas ni causas. */
    static String text(long failed) {
        return "⚠️ Eventos · %d sin entregar tras agotar los intentos. Revísalos en Libro mayor".formatted(failed);
    }
}
