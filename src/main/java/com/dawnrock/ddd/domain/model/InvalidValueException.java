package com.dawnrock.ddd.domain.model;

import java.text.MessageFormat;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Un valor que el dominio rechaza y que puede provocar el usuario: un documento mal escrito, un IBAN no válido, un
 * importe que no es positivo (ADR 0029). Sigue siendo un {@link IllegalArgumentException} (un argumento no válido, 400
 * en la API, no una regla de negocio incumplida) y, como {@link DomainException}, lleva un código y sus datos para que
 * el adaptador de entrada lo traduzca; {@link #getMessage()} es el texto en español, para los logs.
 */
public class InvalidValueException extends IllegalArgumentException implements Translatable {

    /** Clave del mensaje, que el adaptador de entrada usa para traducirlo. */
    private final String code;
    /** Datos del mensaje, en el orden de sus marcas {0}, {1}… */
    private final List<Object> arguments;

    /**
     * Crea el error con el código del mensaje, su texto en español y sus datos.
     *
     * @param code         clave del mensaje
     * @param spanishText  el texto en español con el formato de {@link MessageFormat} ({@code {0}}, {@code {1}}…)
     * @param arguments    los datos del mensaje
     */
    public InvalidValueException(String code, String spanishText, Object... arguments) {
        super(new MessageFormat(spanishText, Locale.ROOT).format(arguments));
        this.code = code;
        // Admite datos null (List.of no): crear el error nunca debe fallar y tapar el error original
        this.arguments = Collections.unmodifiableList(Arrays.asList(arguments.clone()));
    }

    @Override
    public String messageCode() {
        return code;
    }

    @Override
    public List<Object> messageArguments() {
        return arguments;
    }
}
