package com.dawnrock.ddd.adapter.in;

import java.time.Clock;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Eventos de seguridad que, además de escribirse en el log, se guardan para comprobarlos sin leer la salida (#232). El
 * formato de la línea y la ausencia de datos personales los prueba {@code SecurityEventsTests}.
 */
public final class RecordingSecurityEvents extends SecurityEvents {

    /** Un evento registrado: su tipo y su motivo. */
    public record Recorded(SecurityEvent type, String reason) {
    }

    private final List<Recorded> recorded = new CopyOnWriteArrayList<>();

    public RecordingSecurityEvents() {
        super(new OriginPseudonym(), new SecurityAlertsProperties(null, null), (type, count, window) -> { },
                Clock.systemUTC());
    }

    @Override
    public void record(SecurityEvent type, String ip, String reason) {
        recorded.add(new Recorded(type, reason));
        super.record(type, ip, reason);
    }

    /** Las veces que se registró el tipo {@code type}. */
    public long count(SecurityEvent type) {
        return recorded.stream().filter(event -> event.type() == type).count();
    }

    /** Todos los eventos registrados, en orden. */
    public List<Recorded> recorded() {
        return List.copyOf(recorded);
    }
}
