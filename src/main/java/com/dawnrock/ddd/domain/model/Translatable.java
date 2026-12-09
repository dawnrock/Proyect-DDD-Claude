package com.dawnrock.ddd.domain.model;

import java.util.List;

/**
 * Un error que puede ver el usuario (ADR 0029): el dominio no lo traduce, solo dice qué pasó con un código y sus datos.
 * El adaptador de entrada lo convierte en texto con el idioma de la petición; el código es la clave del fichero de
 * mensajes ({@code messages*.properties}) y los argumentos rellenan sus {@code {0}}, {@code {1}}…
 */
public interface Translatable {

    /**
     * Clave del mensaje, estable: {@code error.*} o {@code validation.*}.
     *
     * @return la clave con la que se busca el texto en los ficheros de mensajes
     */
    String messageCode();

    /**
     * Los datos del mensaje, en el orden de sus {@code {0}}, {@code {1}}…
     *
     * @return los argumentos que rellenan los marcadores del texto, en ese orden
     */
    List<Object> messageArguments();
}
