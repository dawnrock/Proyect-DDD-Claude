package com.dawnrock.ddd.adapter.in;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.HexFormat;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * El seudónimo del origen de un evento de seguridad (#232, ADR 0031): los 12 primeros dígitos hexadecimales del
 * HMAC-SHA256 de la {@linkplain LimitKeys clave de límite} de la IP, con una clave aleatoria de 32 bytes que se crea al
 * arrancar y nunca se guarda. Agrupa los eventos de un mismo origen hasta el siguiente reinicio; sin la clave no se
 * puede recuperar la IP probando todas las IPv4. Una IPv6 cuenta por su /64, como en los límites.
 */
public final class OriginPseudonym {

    private static final String ALGORITHM = "HmacSHA256";
    private static final int KEY_BYTES = 32;
    private static final int PSEUDONYM_BYTES = 6;
    private static final String UNKNOWN = "unknown";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final SecretKeySpec key;

    /** Crea el seudónimo con una clave aleatoria nueva, que solo vive en memoria. */
    public OriginPseudonym() {
        byte[] secret = new byte[KEY_BYTES];
        RANDOM.nextBytes(secret);
        this.key = new SecretKeySpec(secret, ALGORITHM);
    }

    /**
     * El seudónimo de la IP {@code ip} (sin IP, el de un origen desconocido).
     *
     * @param ip la IP de origen; nula o vacía si no se conoce
     * @return el seudónimo, con 12 dígitos hexadecimales
     */
    public String of(String ip) {
        String limitKey = ip == null || ip.isBlank() ? UNKNOWN : LimitKeys.of(ip);
        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(key);
            byte[] digest = mac.doFinal(limitKey.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest, 0, PSEUDONYM_BYTES);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HmacSHA256 no está disponible en la JVM", e);
        }
    }
}
