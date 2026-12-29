package com.dawnrock.ddd.adapter.in;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Operaciones de dinero recientes, en memoria (#309, ADR 0037): cuenta las de cada usuario, las de cada IP y las de
 * todas juntas en una ventana deslizante de {@link OperationRateLimitProperties#window()}. Un usuario no puede pasar de
 * {@link OperationRateLimitProperties#maxPerUser()}, una IP de {@link OperationRateLimitProperties#maxPerIp()} y entre
 * todas no pueden pasar de {@link OperationRateLimitProperties#maxTotal()}. El límite total acota la memoria aunque
 * alguien use muchas IP o muchos usuarios. La IP cuenta por su {@linkplain LimitKeys clave}: una IPv6, por su prefijo
 * /64 (#234). Es defensa en profundidad frente a una ráfaga de operaciones que ocuparía los hilos y el lock global de la
 * unidad de trabajo (W20, W13/D3).
 *
 * <p>Cada operación se cuenta al empezar ({@link #register}), en una única operación atómica que mira los tres límites
 * <em>antes</em> de anotarla: así una ráfaga simultánea no pasa de ellos y un límite lleno no se alarga con los
 * intentos que rechaza. A diferencia del límite de altas, no reserva ni devuelve: cuenta toda petición
 * que llega a {@link #register}, tenga éxito o no, porque lo que se quiere acotar es el trabajo que provoca. En REST una
 * petición con el cuerpo inválido la rechaza {@code @Valid} antes del controlador y no llega a contarse; la web comprueba
 * el límite al entrar al POST, así que también cuenta un formulario inválido.
 *
 * <p>Los contadores no se comparten entre instancias y se pierden al reiniciar: basta para una sola instancia. Las
 * entradas caducadas se eliminan al consultarlas y, cada cierto número de operaciones, en bloque. Lo crea
 * {@link SecuritySupport}.
 */
public class OperationRateLimit {

    /** Cada cuántas operaciones se purgan las entradas caducadas de todos los usuarios y todas las IP. */
    private static final int PRUNE_EVERY = 1_000;

    private final OperationRateLimitProperties properties;
    private final Clock clock;
    private final Map<String, Deque<Instant>> byUser = new HashMap<>();
    private final Map<String, Deque<Instant>> byIp = new HashMap<>();
    private final Deque<Instant> total = new ArrayDeque<>();
    private int operationsSincePrune;

    /**
     * Crea el límite con sus valores y con el reloj que fecha cada operación.
     *
     * @param properties límites y ventana de tiempo
     * @param clock      reloj del que se toma el instante actual
     */
    public OperationRateLimit(OperationRateLimitProperties properties, Clock clock) {
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * Cuenta una operación de ese usuario desde esa IP: si algún límite (usuario, IP o total) está lleno, devuelve lo
     * que falta para que caduque la operación más antigua que lo llena y no anota nada; si no, la anota en el usuario,
     * la IP y el total y devuelve vacío.
     *
     * @param ip       la IP de quien hace la operación
     * @param username el usuario que hace la operación
     * @return lo que falta para poder volver a operar, o vacío si la operación se ha contado
     */
    public synchronized Optional<Duration> register(String ip, String username) {
        String ipKey = LimitKeys.of(ip);
        Instant now = clock.instant();
        Duration window = properties.window();
        SlidingWindowCounter.dropExpired(total, now, window);
        Optional<Duration> locked = SlidingWindowCounter.longest(
                SlidingWindowCounter.remainingFor(byUser, username, properties.maxPerUser(), now, window),
                SlidingWindowCounter.remainingFor(byIp, ipKey, properties.maxPerIp(), now, window),
                SlidingWindowCounter.remaining(total, properties.maxTotal(), now, window));
        if (locked.isPresent()) {
            return locked;
        }
        byUser.computeIfAbsent(username, ignored -> new ArrayDeque<>()).addLast(now);
        byIp.computeIfAbsent(ipKey, ignored -> new ArrayDeque<>()).addLast(now);
        total.addLast(now);
        pruneNowAndThen(now);
        return Optional.empty();
    }

    private void pruneNowAndThen(Instant now) {
        if (++operationsSincePrune < PRUNE_EVERY) {
            return;
        }
        operationsSincePrune = 0;
        SlidingWindowCounter.prune(now, properties.window(), byUser, byIp);
    }
}
