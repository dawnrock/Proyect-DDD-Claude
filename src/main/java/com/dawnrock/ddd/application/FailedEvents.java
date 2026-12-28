package com.dawnrock.ddd.application;

import java.util.List;

/**
 * Puerto de salida: los eventos sin entregar (#298), los que han fallado alguna vez y ningún consumidor ha recibido. Un
 * evento recién guardado, que todavía no ha fallado, no es uno de ellos. Se llama dentro de una unidad de trabajo.
 */
public interface FailedEvents {

    /**
     * Cuántos agotaron sus intentos.
     *
     * @return los que nadie entregará si no se reintentan a mano
     */
    long failed();

    /**
     * Cuántos esperan al siguiente intento.
     *
     * @return los que han fallado alguna vez y se volverán a intentar solos
     */
    long retrying();

    /**
     * Los más recientes de los dos grupos.
     *
     * @param limit cuántos como mucho
     * @return los eventos, del más nuevo al más antiguo
     */
    List<FailedEvent> latest(int limit);

    /**
     * Vuelve a ponerlos todos en la cola, con todos sus intentos por delante.
     *
     * @return cuántos eran
     */
    int requeue();
}
