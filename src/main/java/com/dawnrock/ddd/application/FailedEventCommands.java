package com.dawnrock.ddd.application;

/**
 * Puerto de entrada: reintento de los eventos sin entregar (#298). Contrato: {@code docs/contracts/failed-events.md}.
 */
public interface FailedEventCommands {

    /**
     * Vuelve a poner en la cola todos los eventos sin entregar, los que agotaron sus intentos y los que esperan al
     * siguiente: se entregan en la pasada siguiente, con todos sus intentos por delante. Los consumidores toleran recibir
     * un evento dos veces, así que reintentar no duplica nada.
     *
     * @param caller quien pide el reintento
     * @return cuántos eventos se han vuelto a poner en la cola; cero si no había ninguno
     * @throws ForbiddenOperationException si quien lo pide no es administrador
     */
    int retryFailedEvents(Caller caller);
}
