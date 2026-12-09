package com.dawnrock.ddd.adapter.in;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.context.request.WebRequest;

import com.dawnrock.ddd.application.ForbiddenOperationException;
import com.dawnrock.ddd.application.OperationNotAllowedException;

/**
 * El evento de seguridad {@code OPERATION_FORBIDDEN} (#232, ADR 0031), que comparten los manejadores de errores de la
 * API y de la web: una operación reservada que llega al caso de uso y se rechaza ({@link ForbiddenOperationException})
 * deja el evento con su código de mensaje. Otro rechazo, como no ser cliente, no es un evento de seguridad. Lo crea
 * {@link SecurityEventsSupport}.
 */
public class ForbiddenOperationEvents {

    private final SecurityEvents events;
    private final ClientIpResolver clientIps;

    /**
     * Crea el registrador con el registro de eventos y el resolutor de la IP del cliente.
     *
     * @param events    registro de eventos de seguridad donde se anota el rechazo
     * @param clientIps resolutor de la IP del cliente de cada petición
     */
    public ForbiddenOperationEvents(SecurityEvents events, ClientIpResolver clientIps) {
        this.events = events;
        this.clientIps = clientIps;
    }

    /**
     * Registra el evento si {@code rejection} es una operación reservada; la IP sale de la petición.
     *
     * @param rejection rechazo del caso de uso, que puede ser una operación reservada
     * @param request   petición en la que se produjo el rechazo
     */
    public void recordIfForbidden(OperationNotAllowedException rejection, WebRequest request) {
        if (rejection instanceof ForbiddenOperationException forbidden) {
            HttpServletRequest servlet = request instanceof NativeWebRequest web
                    ? web.getNativeRequest(HttpServletRequest.class) : null;
            String ip = servlet == null ? null : clientIps.resolve(servlet);
            events.record(SecurityEvent.OPERATION_FORBIDDEN, ip, forbidden.messageCode());
        }
    }
}
