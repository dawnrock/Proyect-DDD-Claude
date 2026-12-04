package com.dawnrock.ddd.application;

import java.time.Duration;

/**
 * Puerto de salida de los avisos de seguridad (#232, ADR 0031): avisa a una persona de que un tipo de evento de
 * seguridad se ha repetido demasiadas veces. Vive en {@code application}, como {@link CustomerOwnershipRepository},
 * porque los adaptadores de salida solo implementan puertos del hexágono; lo llama el soporte de seguridad de los
 * adaptadores de entrada. Los parámetros son tipos simples y nunca llevan datos personales.
 *
 * <p>Una implementación <strong>no debe bloquear ni lanzar excepciones</strong>: se llama en mitad de un inicio de
 * sesión o de una petición de la API, y un aviso que falla no puede cambiar la respuesta.
 */
public interface SecurityAlerts {

    /**
     * Avisa de que el evento {@code eventType} se ha repetido {@code count} veces en {@code window}.
     *
     * @param eventType nombre del tipo de evento, por ejemplo {@code LOGIN_LOCKED}
     * @param count     veces que se ha repetido dentro de la ventana
     * @param window    duración de la ventana
     */
    void alert(String eventType, int count, Duration window);
}
