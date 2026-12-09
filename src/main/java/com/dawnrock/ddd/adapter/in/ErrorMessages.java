package com.dawnrock.ddd.adapter.in;

import java.util.Locale;

import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;

import com.dawnrock.ddd.domain.model.Translatable;

/**
 * Único traductor de los errores que ve el usuario (#224, ADR 0029), compartido por la API y la web: convierte el
 * código y los datos de un error {@link Translatable} en texto con el idioma de la petición
 * ({@link LocaleContextHolder}, que fija {@link LocaleConfiguration}). Si falta la clave, o el error no es traducible,
 * se muestra su {@code getMessage()}, el texto en español: nunca una clave en bruto.
 *
 * <p>Es un bean de {@link LocaleConfiguration} (no un {@code @Component}) para que lo tengan también los
 * {@code @WebMvcTest}, que cargan los {@code WebMvcConfigurer} pero no los componentes.
 */
public class ErrorMessages {

    private final MessageSource messages;

    /**
     * Crea el traductor con el catálogo de mensajes.
     *
     * @param messages catálogo de mensajes de {@code i18n}
     */
    public ErrorMessages(MessageSource messages) {
        this.messages = messages;
    }

    /**
     * El texto de un error para el usuario, en el idioma de la petición.
     *
     * @param error el error a traducir
     * @return el texto del error en el idioma de la petición
     */
    public String of(Throwable error) {
        return of(error, locale());
    }

    /**
     * El texto de un error en un idioma dado: para quien escribe la respuesta antes del {@code DispatcherServlet}, como
     * la cadena de seguridad de la API, que lo resuelve con el {@code LocaleResolver}.
     *
     * @param error  el error a traducir
     * @param locale idioma en el que se escribe el texto
     * @return el texto traducido, o el mensaje del error si no es traducible o falta su clave
     */
    public String of(Throwable error, Locale locale) {
        if (error instanceof Translatable translatable) {
            return messages.getMessage(translatable.messageCode(), translatable.messageArguments().toArray(),
                    error.getMessage(), locale);
        }
        return error.getMessage();
    }

    /**
     * Un texto fijo de los adaptadores (títulos, avisos), por su clave y con sus datos, en el idioma de la petición.
     *
     * @param code      clave del mensaje en {@code i18n/messages.properties}
     * @param arguments datos que sustituyen a los marcadores {@code {0}}, {@code {1}}… del mensaje
     * @return el texto del mensaje en el idioma de la petición
     */
    public String text(String code, Object... arguments) {
        return text(locale(), code, arguments);
    }

    /**
     * Un texto fijo por su clave, o {@code fallback} si la clave no existe (un código desconocido se muestra tal cual).
     *
     * @param code     clave del mensaje en {@code i18n/messages.properties}
     * @param fallback texto que se devuelve si la clave no existe
     * @return el texto del mensaje en el idioma de la petición, o {@code fallback}
     */
    public String textOrElse(String code, String fallback) {
        return messages.getMessage(code, null, fallback, locale());
    }

    /**
     * Un texto fijo en un idioma dado (ver {@link #of(Throwable, Locale)}).
     *
     * @param locale    idioma en el que se escribe el texto
     * @param code      clave del mensaje en {@code i18n/messages.properties}
     * @param arguments datos que sustituyen a los marcadores {@code {0}}, {@code {1}}… del mensaje
     * @return el texto del mensaje en el idioma dado
     */
    public String text(Locale locale, String code, Object... arguments) {
        return messages.getMessage(code, arguments, locale);
    }

    private static Locale locale() {
        return LocaleContextHolder.getLocale();
    }
}
