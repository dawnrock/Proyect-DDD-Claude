package com.dawnrock.ddd.adapter.in.scheduler;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.scheduling.annotation.Scheduled;

import com.dawnrock.ddd.application.Caller;
import com.dawnrock.ddd.application.CurrencyRevaluation;
import com.dawnrock.ddd.application.RevaluationCommands;
import com.dawnrock.ddd.application.RevaluationResult;
import com.dawnrock.ddd.domain.model.ExchangeRateUnavailableException;

@ExtendWith(OutputCaptureExtension.class)
class GeneralLedgerRevaluationSchedulerTests {

    private final RevaluationCommands commands = mock(RevaluationCommands.class);
    private final GeneralLedgerRevaluationScheduler scheduler = new GeneralLedgerRevaluationScheduler(commands);

    @Test
    @DisplayName("La tarea diaria revaloriza como el sistema por el puerto de entrada y anota el resultado")
    void theDailyTaskRevaluesAsTheSystemAndLogsTheResult(CapturedOutput output) {
        given(commands.revalue(any())).willReturn(new RevaluationResult(List.of(
                new CurrencyRevaluation("GBP", Optional.of(new BigDecimal("1.19")), Optional.of(LocalDate.of(2026, 12, 7)),
                        new BigDecimal("2.00"), CurrencyRevaluation.BOOKED),
                new CurrencyRevaluation("USD", Optional.empty(), Optional.empty(), new BigDecimal("0.00"),
                        CurrencyRevaluation.NO_RATE))));

        scheduler.revalue();

        verify(commands).revalue(Caller.system());
        assertThat(output).contains("Revalorización diaria", "2 divisas", "1 asentadas");
    }

    @Test
    @DisplayName("Si el proveedor de tipos no está disponible la tarea avisa y no lanza la excepción: se reintenta en la siguiente pasada")
    void anUnavailableProviderDoesNotThrowOutOfTheScheduler(CapturedOutput output) {
        given(commands.revalue(any())).willThrow(new ExchangeRateUnavailableException("tiempo de espera", null));

        assertThatCode(scheduler::revalue).doesNotThrowAnyException();

        assertThat(output).contains("Revalorización diaria", "no está disponible");
    }

    @Test
    @DisplayName("Se programa cada día a las 17:00 hora de Madrid, y las dos cosas se pueden cambiar por configuración")
    void itRunsDailyAtFivePmMadridAndBothCanBeConfigured() throws NoSuchMethodException {
        Scheduled scheduled = GeneralLedgerRevaluationScheduler.class.getMethod("revalue")
                .getAnnotation(Scheduled.class);

        assertThat(scheduled.cron()).isEqualTo("${app.general-ledger.revaluation-cron:0 0 17 * * *}");
        assertThat(scheduled.zone()).isEqualTo("${app.general-ledger.revaluation-zone:Europe/Madrid}");
    }
}
