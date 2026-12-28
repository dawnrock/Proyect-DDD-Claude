package com.dawnrock.ddd.application;

/**
 * Puerto de entrada: consulta de los eventos sin entregar (#298), los que ningún consumidor ha podido recibir todavía.
 * Contrato: {@code docs/contracts/failed-events.md}.
 */
public interface FailedEventQueries {

    /**
     * Cuántos eventos hay sin entregar y cuáles son los más recientes.
     *
     * @param caller quien lo consulta
     * @return los eventos sin entregar; sin ninguno, un resumen vacío
     * @throws ForbiddenOperationException si quien lo pide no es administrador
     */
    FailedEventsSummary failedEvents(Caller caller);
}
