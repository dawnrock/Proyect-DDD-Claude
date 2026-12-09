package com.dawnrock.ddd.adapter.in;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Intentos recientes de inicio de sesión, en memoria (#130, ADR 0017). Bloquea la pareja usuario e IP tras
 * {@link LoginAttemptsProperties#maxPerUser()} fallos y la IP entera tras {@link LoginAttemptsProperties#maxPerIp()},
 * durante {@link LoginAttemptsProperties#lockout()} desde el último fallo. Un fallo deja de contar cuando es más antiguo
 * que esa misma ventana. La IP cuenta por su {@linkplain LimitKeys clave}: una IPv6, por su prefijo /64 (#234).
 *
 * <p>Cada intento se <em>reserva</em> como fallo al empezar ({@link #tryAttempt}), antes de comprobar la contraseña, y
 * en la misma operación atómica que mira el bloqueo: así una ráfaga de peticiones simultáneas no prueba más contraseñas
 * que el límite. Si el intento acierta, {@link #succeeded} borra los fallos de su pareja y devuelve la reserva de la IP;
 * si falla por otra causa que no sean las credenciales, {@link #released} devuelve las dos reservas.
 *
 * <p>Todo va sincronizado: un inicio de sesión ya es lento (BCrypt se calcula fuera de aquí) y la sección crítica es
 * corta. Los contadores no se comparten entre instancias y se pierden al reiniciar: basta para una sola instancia. El
 * usuario se recorta en la clave y las entradas caducadas se eliminan al consultarlas y, cada cierto número de
 * intentos, en bloque, para que la memoria no crezca sin límite con usuarios inventados. Lo crea
 * {@link SecuritySupport}.
 */
public class LoginAttempts {

    /** Cada cuántos intentos se purgan las entradas caducadas de todos los usuarios e IP. */
    private static final int PRUNE_EVERY = 1_000;

    /** Longitud máxima del usuario dentro de la clave: nadie tiene un usuario más largo (ver el patrón de usuarios). */
    static final int MAX_USERNAME_IN_KEY = 128;

    private final LoginAttemptsProperties properties;
    private final Clock clock;
    private final Map<String, Deque<Instant>> byUserAndIp = new HashMap<>();
    private final Map<String, Deque<Instant>> byIp = new HashMap<>();
    /** Bloqueos ya anunciados como evento de seguridad, con el instante de su último fallo (#232). */
    private final Map<String, Instant> announcedPairLocks = new HashMap<>();
    private final Map<String, Instant> announcedIpLocks = new HashMap<>();
    private int attemptsSincePrune;

    /**
     * Crea el registro de intentos con sus límites y el reloj que marca el instante de cada fallo.
     *
     * @param properties los límites por usuario y por IP, y la duración del bloqueo
     * @param clock      el reloj con el que se miden las ventanas de los fallos
     */
    public LoginAttempts(LoginAttemptsProperties properties, Clock clock) {
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * Tiempo que le queda al bloqueo de ese usuario desde esa IP; vacío si puede intentarlo.
     *
     * @param username el usuario que intenta entrar
     * @param ip       la IP del cliente
     * @return el tiempo que falta para levantar el bloqueo, o vacío si puede intentarlo
     */
    public synchronized Optional<Duration> lockedFor(String username, String ip) {
        Instant now = clock.instant();
        Optional<Duration> pair = remaining(byUserAndIp, pairKey(username, ip), properties.maxPerUser(), now);
        Optional<Duration> address = remaining(byIp, LimitKeys.of(ip), properties.maxPerIp(), now);
        if (pair.isPresent() && address.isPresent()) {
            return Optional.of(pair.get().compareTo(address.get()) >= 0 ? pair.get() : address.get());
        }
        return pair.isPresent() ? pair : address;
    }

    /**
     * Empieza un intento: si hay bloqueo, devuelve lo que le queda y no reserva nada; si no, lo reserva como fallo de la
     * pareja y de la IP y devuelve vacío.
     *
     * @param username el usuario que intenta entrar
     * @param ip       la IP del cliente
     * @return lo que le queda al bloqueo si lo hay, o vacío si el intento queda reservado
     */
    public synchronized Optional<Duration> tryAttempt(String username, String ip) {
        String key = LimitKeys.of(ip);
        Optional<Duration> locked = lockedFor(username, key);
        if (locked.isPresent()) {
            return locked;
        }
        Instant now = clock.instant();
        record(byUserAndIp, pairKey(username, key), properties.maxPerUser(), now);
        record(byIp, key, properties.maxPerIp(), now);
        pruneNowAndThen(now);
        return Optional.empty();
    }

    /**
     * El intento falló por las credenciales: su reserva ya cuenta como fallo. Dice si este fallo es el que inicia el
     * bloqueo de la pareja o de la IP (#232): solo el primero que lo encuentra, aunque una ráfaga simultánea termine
     * entera con el bloqueo ya puesto. Mientras dura un bloqueo no se reserva nada más, así que se reconoce por el
     * instante de su último fallo; uno nuevo, cuando el anterior caduca, vuelve a contar.
     *
     * @param username el usuario cuyo intento ha fallado
     * @param ip       la IP del cliente
     * @return {@code true} si con este fallo empieza un bloqueo que nadie había anunciado
     */
    public synchronized boolean failed(String username, String ip) {
        Instant now = clock.instant();
        String key = LimitKeys.of(ip);
        boolean pair = startsLock(byUserAndIp, announcedPairLocks, pairKey(username, key), properties.maxPerUser(), now);
        boolean address = startsLock(byIp, announcedIpLocks, key, properties.maxPerIp(), now);
        return pair || address;
    }

    private boolean startsLock(Map<String, Deque<Instant>> attempts, Map<String, Instant> announced, String key, int max,
                               Instant now) {
        if (remaining(attempts, key, max, now).isEmpty()) {
            return false;
        }
        Instant lastFailure = attempts.get(key).peekLast();
        return !lastFailure.equals(announced.put(key, lastFailure));
    }

    /**
     * El intento acertó: se borran los fallos de la pareja y se devuelve la reserva de la IP.
     *
     * @param username el usuario que ha entrado
     * @param ip       la IP del cliente
     */
    public synchronized void succeeded(String username, String ip) {
        byUserAndIp.remove(pairKey(username, ip));
        undoLast(byIp, LimitKeys.of(ip));
    }

    /**
     * El intento terminó sin que fallaran las credenciales (cuenta deshabilitada...): se devuelven sus dos reservas.
     *
     * @param username el usuario del intento
     * @param ip       la IP del cliente
     */
    public synchronized void released(String username, String ip) {
        undoLast(byUserAndIp, pairKey(username, ip));
        undoLast(byIp, LimitKeys.of(ip));
    }

    private Optional<Duration> remaining(Map<String, Deque<Instant>> attempts, String key, int max, Instant now) {
        Deque<Instant> recent = attempts.get(key);
        if (recent == null) {
            return Optional.empty();
        }
        dropExpired(recent, now);
        if (recent.isEmpty()) {
            attempts.remove(key);
            return Optional.empty();
        }
        if (recent.size() < max) {
            return Optional.empty();
        }
        return Optional.of(Duration.between(now, recent.peekLast().plus(properties.lockout())));
    }

    private void record(Map<String, Deque<Instant>> attempts, String key, int max, Instant now) {
        Deque<Instant> recent = attempts.computeIfAbsent(key, ignored -> new ArrayDeque<>());
        dropExpired(recent, now);
        recent.addLast(now);
        // Solo importan los últimos max fallos: con ellos se decide el bloqueo y su final
        while (recent.size() > max) {
            recent.removeFirst();
        }
    }

    private static void undoLast(Map<String, Deque<Instant>> attempts, String key) {
        Deque<Instant> recent = attempts.get(key);
        if (recent != null) {
            recent.pollLast();
            if (recent.isEmpty()) {
                attempts.remove(key);
            }
        }
    }

    private void dropExpired(Deque<Instant> recent, Instant now) {
        Instant oldestThatCounts = now.minus(properties.lockout());
        while (!recent.isEmpty() && !recent.peekFirst().isAfter(oldestThatCounts)) {
            recent.removeFirst();
        }
    }

    private void pruneNowAndThen(Instant now) {
        if (++attemptsSincePrune < PRUNE_EVERY) {
            return;
        }
        attemptsSincePrune = 0;
        for (Map<String, Deque<Instant>> attempts : List.of(byUserAndIp, byIp)) {
            attempts.values().removeIf(recent -> {
                dropExpired(recent, now);
                return recent.isEmpty();
            });
        }
        // Un bloqueo anunciado deja de importar cuando caduca: su clave ya puede volver a bloquearse y anunciarse
        Instant oldestThatCounts = now.minus(properties.lockout());
        for (Map<String, Instant> announced : List.of(announcedPairLocks, announcedIpLocks)) {
            announced.values().removeIf(lastFailure -> !lastFailure.isAfter(oldestThatCounts));
        }
    }

    private static String pairKey(String username, String ip) {
        String user = username == null ? "" : Usernames.normalize(username);
        if (user.length() > MAX_USERNAME_IN_KEY) {
            user = user.substring(0, MAX_USERNAME_IN_KEY);
        }
        return user + '|' + LimitKeys.of(ip);
    }
}
