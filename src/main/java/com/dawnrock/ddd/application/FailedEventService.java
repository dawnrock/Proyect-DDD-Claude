package com.dawnrock.ddd.application;

import java.util.List;

import lombok.extern.slf4j.Slf4j;

/**
 * Los eventos sin entregar (#298): el administrador ve cuántos hay y los vuelve a poner en la cola. Reintentar es seguro
 * porque los consumidores toleran recibir un evento dos veces: el libro mayor asienta cada suceso una sola vez.
 */
@Slf4j
public class FailedEventService implements FailedEventQueries, FailedEventCommands {

    private final FailedEvents events;
    private final UnitOfWork unitOfWork;

    /**
     * Crea el servicio.
     *
     * @param events     los eventos sin entregar
     * @param unitOfWork unidad de trabajo de cada caso de uso
     */
    public FailedEventService(FailedEvents events, UnitOfWork unitOfWork) {
        this.events = events;
        this.unitOfWork = unitOfWork;
    }

    @Override
    public FailedEventsSummary failedEvents(Caller caller) {
        requireAdministrator(caller);
        return unitOfWork.execute(() -> {
            List<FailedEventSummary> latest = events.latest(FailedEventsSummary.MAX_LATEST).stream()
                    .map(event -> new FailedEventSummary(event.type(), event.accountId(), event.occurredOn(),
                            event.nextAttemptAt()))
                    .toList();
            return new FailedEventsSummary(events.failed(), events.retrying(), latest);
        });
    }

    @Override
    public int retryFailedEvents(Caller caller) {
        requireAdministrator(caller);
        int requeued = unitOfWork.execute(events::requeue);
        log.info("Auditoría · eventos sin entregar · reintentados {} · por {}", requeued, caller.username());
        return requeued;
    }

    private static void requireAdministrator(Caller caller) {
        if (!caller.admin()) {
            throw ForbiddenOperationException.manageFailedEvents();
        }
    }
}
