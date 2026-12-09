package com.dawnrock.ddd.application;

import java.text.MessageFormat;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

import com.dawnrock.ddd.domain.model.Translatable;

/**
 * Base de los errores de aplicación "el recurso pedido no existe" (por ejemplo, una cuenta con un id
 * desconocido). La presentación los traduce a 404. No es una regla de negocio: el dominio no sabe si
 * algo existe, eso lo decide el caso de uso al consultar la persistencia.
 */
public abstract class NotFoundException extends RuntimeException implements Translatable {

    /** Código con el que el adaptador de entrada traduce el mensaje (ADR 0029). */
    private final String code;
    /** Datos del mensaje, que el adaptador de entrada usa al traducirlo. */
    private final List<Object> arguments;

    /**
     * Con un código y sus datos para que el adaptador de entrada lo traduzca (ADR 0029); el texto en español, con el
     * formato de {@link MessageFormat}, es el de {@link #getMessage()} para los logs.
     *
     * @param code        código del mensaje para traducirlo
     * @param spanishText texto en español del mensaje, con el formato de {@link MessageFormat}
     * @param arguments   datos que se insertan en el texto; pueden ser {@code null}
     */
    protected NotFoundException(String code, String spanishText, Object... arguments) {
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
