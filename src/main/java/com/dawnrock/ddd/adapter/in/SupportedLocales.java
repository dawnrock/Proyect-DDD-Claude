package com.dawnrock.ddd.adapter.in;

import java.util.List;
import java.util.Locale;

/**
 * Idiomas en los que se sirve la aplicación (#223, ADR 0029). El primero, el español, es el idioma por defecto y el de
 * respaldo: el de {@code messages.properties}. Cada idioma de la lista tiene su {@code messages_<idioma>.properties}
 * (lo comprueba {@code MessageBundlesTests}). Se comparan solo por el idioma: {@code en-GB} es inglés.
 */
public final class SupportedLocales {

    /** Idioma por defecto y de respaldo. */
    public static final Locale DEFAULT = Locale.of("es");

    private static final List<Locale> ALL = List.of(DEFAULT, Locale.of("en"), Locale.of("ca"), Locale.of("eu"));

    private SupportedLocales() {
    }

    /**
     * Los idiomas soportados, con el idioma por defecto primero.
     *
     * @return la lista inmutable de idiomas soportados
     */
    public static List<Locale> all() {
        return ALL;
    }

    /**
     * Si el idioma de {@code locale} es uno de los soportados, sin mirar el país.
     *
     * @param locale el idioma que se comprueba; puede ser {@code null}
     * @return {@code true} si el idioma es soportado; {@code false} si es {@code null}
     */
    public static boolean isSupported(Locale locale) {
        return locale != null && ALL.stream().anyMatch(supported -> supported.getLanguage().equals(locale.getLanguage()));
    }

    /**
     * El idioma soportado que mejor encaja con una cabecera {@code Accept-Language}, por orden de preferencia, o el
     * idioma por defecto si no trae ninguno soportado. Una cabecera mal formada no es un error: también da el idioma
     * por defecto.
     *
     * @param acceptLanguage valor de la cabecera {@code Accept-Language}; puede ser {@code null}
     * @return el idioma soportado que mejor encaja, o el idioma por defecto
     */
    public static Locale bestMatch(String acceptLanguage) {
        if (acceptLanguage == null || acceptLanguage.isBlank()) {
            return DEFAULT;
        }
        try {
            Locale match = Locale.lookup(Locale.LanguageRange.parse(acceptLanguage), ALL);
            return match == null ? DEFAULT : match;
        } catch (IllegalArgumentException malformed) {
            return DEFAULT;
        }
    }
}
