package com.dawnrock.ddd.adapter.in;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Altas de clientes recientes, en memoria (#131, ADR 0018). Cuenta las altas de cada IP y las de todas juntas en una
 * ventana deslizante de {@link SignUpLimitProperties#window()}: una IP no puede pasar de
 * {@link SignUpLimitProperties#maxPerIp()} y entre todas no pueden pasar de {@link SignUpLimitProperties#maxTotal()}.
 * El límite global acota la memoria que ocupan las altas aunque alguien use muchas IP; mientras está lleno, nadie puede
 * darse de alta. Además, tras {@link SignUpLimitProperties#maxFailuresPerIp()} altas fallidas que revelan un usuario o
 * un documento existentes ({@link #recordFailure}), esa IP no puede intentar más altas dentro de la ventana (#139): así
 * no se puede sondear sin límite qué usuarios o documentos existen. La IP cuenta por su {@linkplain LimitKeys clave}:
 * una IPv6, por su prefijo /64 (#234).
 *
 * <p>Cada alta se <em>reserva</em> al empezar ({@link #tryReserve}), en la misma operación atómica que mira los dos
 * límites, para que una ráfaga de peticiones simultáneas no pase de ellos. Si el alta falla, {@link #release} devuelve
 * la reserva: solo cuentan las altas que crearon un cliente. {@link #lockedFor} consulta sin reservar.
 *
 * <p>Los contadores no se comparten entre instancias y se pierden al reiniciar: basta para una sola instancia. Las
 * entradas caducadas se eliminan al consultarlas y, cada cierto número de reservas, en bloque. Lo crea
 * {@link SecuritySupport}.
 */
public class SignUpLimit {

    /** Cada cuántas reservas se purgan las entradas caducadas de todas las IP. */
    private static final int PRUNE_EVERY = 1_000;

    private final SignUpLimitProperties properties;
    private final Clock clock;
    private final Map<String, Deque<Instant>> byIp = new HashMap<>();
    private final Deque<Instant> total = new ArrayDeque<>();
    private final Map<String, Deque<Instant>> failuresByIp = new HashMap<>();
    private int reservationsSincePrune;

    /**
     * Crea el límite con sus valores y con el reloj que fecha cada alta y cada fallo.
     *
     * @param properties límites y ventana de tiempo
     * @param clock reloj del que se toma el instante actual
     */
    public SignUpLimit(SignUpLimitProperties properties, Clock clock) {
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * Tiempo que le falta a esa IP para poder darse de alta; vacío si puede. No reserva nada.
     *
     * @param ip la IP del cliente
     * @return el tiempo de espera, o vacío si puede darse de alta
     */
    public synchronized Optional<Duration> lockedFor(String ip) {
        String key = LimitKeys.of(ip);
        Instant now = clock.instant();
        dropExpired(total, now);
        return longest(
                remainingFor(byIp, key, properties.maxPerIp(), now),
                remaining(total, properties.maxTotal(), now),
                remainingFor(failuresByIp, key, properties.maxFailuresPerIp(), now));
    }

    /**
     * Empieza un alta: si algún límite está lleno, devuelve lo que falta y no reserva nada; si no, la anota en la IP y
     * en el total y devuelve vacío.
     *
     * @param ip la IP del cliente
     * @return lo que falta para poder darse de alta, o vacío si la reserva se ha hecho
     */
    public synchronized Optional<Duration> tryReserve(String ip) {
        Optional<Duration> locked = lockedFor(ip);
        if (locked.isPresent()) {
            return locked;
        }
        Instant now = clock.instant();
        byIp.computeIfAbsent(LimitKeys.of(ip), ignored -> new ArrayDeque<>()).addLast(now);
        total.addLast(now);
        pruneNowAndThen(now);
        return Optional.empty();
    }

    /**
     * Un alta falló porque el usuario o el documento ya existían (#139): cuenta para el límite de fallos de la IP. Solo
     * cuentan los {@link SignUpLimitProperties#maxFailuresPerIp()} últimos.
     *
     * @param ip la IP del cliente
     * @return {@code true} si este fallo es el que llena la ventana e inicia el bloqueo de sondeo (#232)
     */
    public synchronized boolean recordFailure(String ip) {
        Instant now = clock.instant();
        Deque<Instant> recent = failuresByIp.computeIfAbsent(LimitKeys.of(ip), ignored -> new ArrayDeque<>());
        dropExpired(recent, now);
        boolean wasLocked = recent.size() >= properties.maxFailuresPerIp();
        recent.addLast(now);
        while (recent.size() > properties.maxFailuresPerIp()) {
            recent.removeFirst();
        }
        pruneNowAndThen(now);
        return !wasLocked && recent.size() >= properties.maxFailuresPerIp();
    }

    /**
     * El alta falló: se devuelve su reserva de la IP y del total.
     *
     * @param ip la IP del cliente cuya alta falló
     */
    public synchronized void release(String ip) {
        String key = LimitKeys.of(ip);
        Deque<Instant> recent = byIp.get(key);
        if (recent == null || recent.isEmpty()) {
            return;
        }
        recent.pollLast();
        if (recent.isEmpty()) {
            byIp.remove(key);
        }
        total.pollLast();
    }

    private Optional<Duration> remainingFor(Map<String, Deque<Instant>> byKey, String ip, int max, Instant now) {
        Deque<Instant> recent = byKey.get(ip);
        if (recent == null) {
            return Optional.empty();
        }
        dropExpired(recent, now);
        if (recent.isEmpty()) {
            byKey.remove(ip);
            return Optional.empty();
        }
        return remaining(recent, max, now);
    }

    @SafeVarargs
    private static Optional<Duration> longest(Optional<Duration>... remaining) {
        return Arrays.stream(remaining).flatMap(Optional::stream).max(Duration::compareTo);
    }

    private Optional<Duration> remaining(Deque<Instant> recent, int max, Instant now) {
        if (recent.size() < max) {
            return Optional.empty();
        }
        // Nunca hay más de max (solo se reserva con sitio y los fallos se recortan): hay sitio cuando caduque la más antigua
        return Optional.of(Duration.between(now, recent.peekFirst().plus(properties.window())));
    }

    private void dropExpired(Deque<Instant> recent, Instant now) {
        Instant oldestThatCounts = now.minus(properties.window());
        while (!recent.isEmpty() && !recent.peekFirst().isAfter(oldestThatCounts)) {
            recent.removeFirst();
        }
    }

    private void pruneNowAndThen(Instant now) {
        if (++reservationsSincePrune < PRUNE_EVERY) {
            return;
        }
        reservationsSincePrune = 0;
        for (Map<String, Deque<Instant>> byKey : List.of(byIp, failuresByIp)) {
            byKey.values().removeIf(recent -> {
                dropExpired(recent, now);
                return recent.isEmpty();
            });
        }
    }
}
