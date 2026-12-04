package com.dawnrock.ddd.adapter.in;

import java.time.Clock;

/** Eventos de seguridad para los tests que no prueban los avisos (#232). */
public final class SecurityEventsFixture {

    private SecurityEventsFixture() {
    }

    /** Registra los eventos en el log y nunca avisa. */
    public static SecurityEvents withoutAlerts() {
        return withoutAlerts(new OriginPseudonym());
    }

    static SecurityEvents withoutAlerts(OriginPseudonym origins) {
        return new SecurityEvents(origins, new SecurityAlertsProperties(null, null), (type, count, window) -> { },
                Clock.systemUTC());
    }
}
