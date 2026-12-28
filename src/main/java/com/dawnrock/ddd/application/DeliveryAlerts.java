package com.dawnrock.ddd.application;

/**
 * Puerto de salida de los avisos de entrega (#298): avisa a una persona de que hay eventos que agotaron sus intentos, para
 * que los revise en el libro mayor. Vive en {@code application}, como {@link SecurityAlerts}, y tampoco lleva datos de
 * nadie: solo cuántos son.
 *
 * <p>Una implementación <strong>no debe bloquear</strong>: se llama desde la tarea que entrega los eventos.
 */
public interface DeliveryAlerts {

    /**
     * Avisa de cuántos eventos hay sin entregar que ya no se reintentan solos.
     *
     * @param failed cuántos agotaron sus intentos, contando los de avisos anteriores que siguen sin entregar
     */
    void undelivered(long failed);
}
