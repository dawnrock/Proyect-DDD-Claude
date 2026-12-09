package com.dawnrock.ddd.adapter.in;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.EnumMap;
import java.util.Map;
import java.util.OptionalInt;
import java.util.regex.Pattern;

import com.dawnrock.ddd.application.SecurityAlerts;

import lombok.extern.slf4j.Slf4j;

/**
 * El único que escribe en el logger {@code security} (#232, ADR 0031): una línea {@code WARN} por evento, con un
 * formato común y estable para herramientas,
 *
 * <pre>event=LOGIN_LOCKED origin=3f9a1c07b2de reason=too-many-failures</pre>
 *
 * <p>Nunca lleva datos personales ni secretos: ni el usuario, ni el correo, ni el documento, ni el IBAN, ni el
 * {@code sub} de Auth0, ni la IP, ni la URL, ni un token, ni el mensaje de una excepción. El origen es un
 * {@link OriginPseudonym seudónimo} y el motivo, una constante o un código; como un código OAuth2 puede venir de la
 * petición, todo lo que no sea {@code [A-Za-z0-9._-]} se cambia por {@code _} y se corta en
 * {@value #MAX_REASON_LENGTH} caracteres, para que nadie pueda falsear líneas del log.
 *
 * <p>Además cuenta los eventos de cada tipo: cuando la {@linkplain SecurityAlertsProperties#window() ventana} reúne
 * {@linkplain SecurityAlertsProperties#threshold() umbral} eventos de un tipo, avisa <em>una vez</em> por el puerto
 * {@link SecurityAlerts} y ese tipo queda en silencio durante una ventana. Solo guarda los últimos instantes de cada
 * tipo, y los tipos son fijos, así que la memoria está acotada. Un aviso que falla nunca llega al llamador. Los
 * contadores se pierden al reiniciar. Lo crea {@link SecuritySupport}.
 */
@Slf4j(topic = "security")
public class SecurityEvents {

    static final int MAX_REASON_LENGTH = 64;
    private static final Pattern UNSAFE = Pattern.compile("[^A-Za-z0-9._-]");
    private static final String NO_REASON = "-";

    private final OriginPseudonym origins;
    private final SecurityAlertsProperties properties;
    private final SecurityAlerts alerts;
    private final Clock clock;
    private final Map<SecurityEvent, Deque<Instant>> recent = new EnumMap<>(SecurityEvent.class);
    private final Map<SecurityEvent, Instant> silentUntil = new EnumMap<>(SecurityEvent.class);

    /**
     * Crea los eventos de seguridad con el seudónimo de origen, los límites, el puerto de los avisos y el reloj.
     *
     * @param origins    el seudónimo de la IP de cada evento
     * @param properties el umbral y la ventana de los avisos
     * @param alerts     el puerto de los avisos; sin adaptador, como en los tests web, uno que no hace nada
     * @param clock      el reloj del núcleo
     */
    public SecurityEvents(OriginPseudonym origins, SecurityAlertsProperties properties, SecurityAlerts alerts,
                          Clock clock) {
        this.origins = origins;
        this.properties = properties;
        this.alerts = alerts;
        this.clock = clock;
    }

    /**
     * Registra un evento de seguridad y, si con él se llega al umbral, avisa.
     *
     * @param type   el tipo de evento
     * @param ip     la IP del cliente (la da {@link ClientIpResolver}); solo se escribe su seudónimo
     * @param reason el motivo: una constante o un código, nunca un dato de nadie
     */
    public void record(SecurityEvent type, String ip, String reason) {
        log.warn("event={} origin={} reason={}", type.name(), origins.of(ip), clean(reason));
        countAndCheck(type).ifPresent(count -> alert(type, count));
    }

    /** Anota el evento y devuelve las veces que se ha repetido si con él toca avisar. */
    private synchronized OptionalInt countAndCheck(SecurityEvent type) {
        Instant now = clock.instant();
        Deque<Instant> instants = recent.computeIfAbsent(type, ignored -> new ArrayDeque<>());
        instants.addLast(now);
        Instant oldestThatCounts = now.minus(properties.window());
        while (!instants.isEmpty() && !instants.peekFirst().isAfter(oldestThatCounts)) {
            instants.removeFirst();
        }
        while (instants.size() > properties.threshold()) {
            instants.removeFirst();
        }
        Instant silence = silentUntil.get(type);
        if (instants.size() < properties.threshold() || silence != null && now.isBefore(silence)) {
            return OptionalInt.empty();
        }
        silentUntil.put(type, now.plus(properties.window()));
        return OptionalInt.of(instants.size());
    }

    private void alert(SecurityEvent type, int count) {
        try {
            alerts.alert(type.name(), count, properties.window());
        } catch (RuntimeException e) {
            log.warn("No se pudo enviar el aviso de seguridad: {}", e.getClass().getSimpleName());
        }
    }

    private static String clean(String reason) {
        if (reason == null || reason.isBlank()) {
            return NO_REASON;
        }
        String safe = UNSAFE.matcher(reason).replaceAll("_");
        return safe.length() > MAX_REASON_LENGTH ? safe.substring(0, MAX_REASON_LENGTH) : safe;
    }
}
