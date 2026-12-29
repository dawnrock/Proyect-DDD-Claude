package com.dawnrock.ddd.adapter.in;

import java.time.Duration;
import java.util.Objects;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Límite de peticiones por operación de dinero ({@code app.security.operations.*}, #309, ADR 0037). Cuenta las
 * operaciones (ingreso, reintegro, transferencia, asiento manual y apertura con depósito) de cada usuario y de cada IP
 * en una ventana deslizante: defensa en profundidad frente a una ráfaga que, con una sesión válida, ocuparía los hilos
 * y el lock global de la unidad de trabajo (W20, W13/D3). No sustituye al límite de inicio de sesión (ADR 0017) ni al
 * de altas (ADR 0018).
 *
 * @param maxPerUser operaciones de un usuario dentro de la ventana (20 por defecto)
 * @param maxPerIp   operaciones desde una IP dentro de la ventana (40 por defecto); una IPv6 cuenta por su prefijo /64
 * @param maxTotal   operaciones desde todas las IP juntas dentro de la ventana (200 por defecto): acota la memoria que
 *                   ocupan aunque se usen muchas IP o usuarios
 * @param window     ventana deslizante en la que cuentan las operaciones (un minuto por defecto)
 */
@ConfigurationProperties(prefix = "app.security.operations")
public record OperationRateLimitProperties(Integer maxPerUser, Integer maxPerIp, Integer maxTotal, Duration window) {

    static final int DEFAULT_MAX_PER_USER = 20;
    static final int DEFAULT_MAX_PER_IP = 40;
    static final int DEFAULT_MAX_TOTAL = 200;
    static final Duration DEFAULT_WINDOW = Duration.ofMinutes(1);

    /**
     * Valida los límites y pone el valor por defecto donde falte uno. Lanza {@link IllegalStateException} si algún
     * límite o la ventana no son positivos, o si el total es menor que el de una IP o que el de un usuario.
     *
     * @param maxPerUser operaciones de un usuario dentro de la ventana; {@code null} para el valor por defecto
     * @param maxPerIp   operaciones desde una IP dentro de la ventana; {@code null} para el valor por defecto
     * @param maxTotal   operaciones desde todas las IP juntas dentro de la ventana; {@code null} para el valor por defecto
     * @param window     ventana deslizante; {@code null} para el valor por defecto
     */
    public OperationRateLimitProperties {
        maxPerUser = Objects.requireNonNullElse(maxPerUser, DEFAULT_MAX_PER_USER);
        maxPerIp = Objects.requireNonNullElse(maxPerIp, DEFAULT_MAX_PER_IP);
        maxTotal = Objects.requireNonNullElse(maxTotal, DEFAULT_MAX_TOTAL);
        window = Objects.requireNonNullElse(window, DEFAULT_WINDOW);
        if (maxPerUser < 1 || maxPerIp < 1 || maxTotal < 1 || window.isNegative() || window.isZero()) {
            throw new IllegalStateException("El límite de operaciones de dinero debe ser positivo");
        }
        if (maxTotal < maxPerIp || maxTotal < maxPerUser) {
            throw new IllegalStateException("El límite total de operaciones no puede ser menor que el de una IP o un usuario");
        }
    }
}
