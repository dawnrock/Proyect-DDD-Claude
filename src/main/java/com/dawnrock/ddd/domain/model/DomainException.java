package com.dawnrock.ddd.domain.model;

import java.text.MessageFormat;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Regla de negocio incumplida. Lleva un código y sus datos para que el adaptador de entrada la traduzca (ADR 0029);
 * {@link #getMessage()} es el texto en español, para los logs, el mismo que el de {@code messages.properties}.
 */
public abstract class DomainException extends RuntimeException implements Translatable {

    /** Clave del mensaje, que el adaptador de entrada usa para traducirlo. */
    private final String code;
    /** Datos del mensaje, en el orden de sus marcas {0}, {1}… */
    private final List<Object> arguments;

    /**
     * Crea la excepción con el código del mensaje, su texto en español y sus datos.
     *
     * @param code         clave del mensaje
     * @param spanishText  el texto en español con el formato de {@link MessageFormat} ({@code {0}}, {@code {1}}…)
     * @param arguments    los datos del mensaje
     */
    protected DomainException(String code, String spanishText, Object... arguments) {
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
