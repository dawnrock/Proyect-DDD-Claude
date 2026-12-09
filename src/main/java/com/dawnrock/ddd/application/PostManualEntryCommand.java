package com.dawnrock.ddd.application;

import java.util.List;
import java.util.Objects;

import com.dawnrock.ddd.domain.model.InvalidValueException;

/**
 * Orden de asentar un asiento manual (#260). Valida su formato al construirse: motivo no en blanco y de 500 caracteres
 * como mucho, y como mucho {@link #MAX_LINES} líneas (un límite técnico de la entrada). Que haya al menos dos líneas y
 * que cuadren lo decide el dominio (R38, R43).
 *
 * @param reason por qué se asienta; queda en el asiento
 * @param lines  las líneas del asiento
 */
public record PostManualEntryCommand(String reason, List<ManualLineCommand> lines) {

    /** Longitud máxima del motivo de un asiento manual o de una anulación. */
    public static final int MAX_REASON_LENGTH = 500;

    /** Número máximo de líneas de un asiento manual: un límite técnico de la entrada, no una regla de negocio. */
    public static final int MAX_LINES = 20;

    /**
     * Valida que el motivo y las líneas estén presentes, que el motivo no exceda su longitud y que no haya más de
     * {@link #MAX_LINES} líneas.
     */
    public PostManualEntryCommand {
        Objects.requireNonNull(reason, "reason");
        lines = List.copyOf(Objects.requireNonNull(lines, "lines"));
        CommandValidation.requireReason(reason, MAX_REASON_LENGTH);
        if (lines.size() > MAX_LINES) {
            throw new InvalidValueException("validation.journal-entry.lines-max",
                    "Un asiento manual tiene como mucho %d líneas".formatted(MAX_LINES));
        }
    }

    /**
     * El asiento de dos líneas de la web: una al debe y otra al haber por el mismo importe.
     *
     * @param reason motivo del asiento
     * @param debit  línea al debe
     * @param credit línea al haber
     * @return el asiento con esas dos líneas
     */
    public static PostManualEntryCommand of(String reason, ManualLineCommand debit, ManualLineCommand credit) {
        return new PostManualEntryCommand(reason, List.of(debit, credit));
    }
}
