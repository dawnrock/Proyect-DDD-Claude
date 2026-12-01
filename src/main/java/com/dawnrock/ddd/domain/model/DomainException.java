package com.dawnrock.ddd.domain.model;

import java.text.MessageFormat;
import java.util.List;
import java.util.Locale;

/**
 * Regla de negocio incumplida. Lleva un código y sus datos para que el adaptador de entrada la traduzca (ADR 0029);
 * {@link #getMessage()} es el texto en español, para los logs, el mismo que el de {@code messages.properties}.
 */
public abstract class DomainException extends RuntimeException implements Translatable {

    private final String code;
    private final List<Object> arguments;

    /**
     * @param code         clave del mensaje
     * @param spanishText  el texto en español con el formato de {@link MessageFormat} ({@code {0}}, {@code {1}}…)
     * @param arguments    los datos del mensaje
     */
    protected DomainException(String code, String spanishText, Object... arguments) {
        super(new MessageFormat(spanishText, Locale.ROOT).format(arguments));
        this.code = code;
        this.arguments = List.of(arguments);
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
