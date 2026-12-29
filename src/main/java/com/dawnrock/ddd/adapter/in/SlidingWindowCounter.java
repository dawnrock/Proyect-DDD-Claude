package com.dawnrock.ddd.adapter.in;

import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Deque;
import java.util.Map;
import java.util.Optional;

/**
 * Mecánica común de los límites de seguridad por ventana deslizante en memoria: el de inicio de sesión (ADR 0017), el
 * de altas (ADR 0018) y el de operaciones de dinero (ADR 0037). Cada límite guarda, por clave (usuario o IP), una cola
 * de instantes con las acciones recientes; estos métodos caducan las entradas viejas, calculan lo que falta para que
 * haya sitio y purgan en bloque. La ventana y los contadores son del límite que llama; esta clase no guarda estado.
 */
final class SlidingWindowCounter {

    private SlidingWindowCounter() {
    }

    /**
     * Elimina del frente de la cola las entradas que ya no caen dentro de la ventana contada desde {@code now}.
     *
     * @param recent cola de instantes, del más antiguo al más reciente
     * @param now    instante actual
     * @param window ventana deslizante
     */
    static void dropExpired(Deque<Instant> recent, Instant now, Duration window) {
        Instant oldestThatCounts = now.minus(window);
        while (!recent.isEmpty() && !recent.peekFirst().isAfter(oldestThatCounts)) {
            recent.removeFirst();
        }
    }

    /**
     * Lo que falta para que haya sitio en una cola: vacío si aún no llega a {@code max}; si no, el tiempo hasta que
     * caduque la entrada más antigua.
     *
     * @param recent cola de instantes, del más antiguo al más reciente
     * @param max    número máximo de entradas que caben en la ventana
     * @param now    instante actual
     * @param window ventana deslizante
     * @return el tiempo de espera, o vacío si hay sitio
     */
    static Optional<Duration> remaining(Deque<Instant> recent, int max, Instant now, Duration window) {
        if (recent.size() < max) {
            return Optional.empty();
        }
        // Nunca hay más de max (solo se anota con sitio): hay sitio cuando caduque la más antigua
        return Optional.of(Duration.between(now, recent.peekFirst().plus(window)));
    }

    /**
     * Como {@link #remaining}, pero para la cola de una clave de un mapa: caduca sus entradas, quita la clave si queda
     * vacía y devuelve lo que falta.
     *
     * @param byKey  mapa de colas por clave (usuario o IP)
     * @param key    la clave que se consulta
     * @param max    número máximo de entradas que caben en la ventana
     * @param now    instante actual
     * @param window ventana deslizante
     * @return el tiempo de espera de esa clave, o vacío si hay sitio
     */
    static Optional<Duration> remainingFor(Map<String, Deque<Instant>> byKey, String key, int max, Instant now,
            Duration window) {
        Deque<Instant> recent = byKey.get(key);
        if (recent == null) {
            return Optional.empty();
        }
        dropExpired(recent, now, window);
        if (recent.isEmpty()) {
            byKey.remove(key);
            return Optional.empty();
        }
        return remaining(recent, max, now, window);
    }

    /**
     * La mayor de varias esperas, o vacío si ninguna tiene valor.
     *
     * @param remaining las esperas que se comparan
     * @return la mayor, o vacío si todas están vacías
     */
    @SafeVarargs
    static Optional<Duration> longest(Optional<Duration>... remaining) {
        return Arrays.stream(remaining).flatMap(Optional::stream).max(Duration::compareTo);
    }

    /**
     * Purga en bloque las colas caducadas de los mapas dados y quita las claves que quedan vacías.
     *
     * @param now    instante actual
     * @param window ventana deslizante
     * @param maps   mapas de colas por clave que se purgan
     */
    @SafeVarargs
    static void prune(Instant now, Duration window, Map<String, Deque<Instant>>... maps) {
        for (Map<String, Deque<Instant>> byKey : maps) {
            byKey.values().removeIf(recent -> {
                dropExpired(recent, now, window);
                return recent.isEmpty();
            });
        }
    }
}
