package com.dawnrock.ddd.adapter.in.scheduler;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.dawnrock.ddd.application.Caller;
import com.dawnrock.ddd.application.RevaluationCommands;
import com.dawnrock.ddd.application.RevaluationResult;
import com.dawnrock.ddd.domain.model.ExchangeRateUnavailableException;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Adaptador de entrada programado (#261): cada día, después de que el BCE publique sus tipos, revaloriza la posición en
 * divisa al tipo del día. Como el botón de la web y la API REST, solo usa el puerto de entrada
 * {@link RevaluationCommands}; aquí quien llama al hexágono es el reloj, como {@link Caller#system()}.
 *
 * <p>Si el proveedor no está disponible no se asienta nada (R46) y la tarea solo avisa: la siguiente pasada (mañana, o el
 * botón) lo reintenta. Una pasada con los mismos tipos que otra anterior no asienta nada más.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class GeneralLedgerRevaluationScheduler {

    private final RevaluationCommands commands;

    /** Todos los días a las 17:00 hora de Madrid (cambiable con {@code app.general-ledger.revaluation-cron} y {@code -zone}). */
    @Scheduled(cron = "${app.general-ledger.revaluation-cron:0 0 17 * * *}",
            zone = "${app.general-ledger.revaluation-zone:Europe/Madrid}")
    public void revalue() {
        try {
            RevaluationResult result = commands.revalue(Caller.system());
            log.info("Revalorización diaria: {} divisas, {} asentadas", result.currencies().size(), result.booked());
        } catch (ExchangeRateUnavailableException unavailable) {
            log.warn("Revalorización diaria: el servicio de tipos de cambio no está disponible, no se asienta nada y se "
                    + "reintentará en la siguiente pasada: {}", unavailable.getMessage());
        }
    }
}
