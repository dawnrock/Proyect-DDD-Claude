package com.dawnrock.ddd.adapter.in;

import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.StringJoiner;

/**
 * Clave con la que cuentan los límites por IP: el de intentos de inicio de sesión (ADR 0017) y el de altas (ADR 0018).
 * Una IPv4 es su propia clave; una IPv6 cuenta por su prefijo /64, porque un cliente suele tener un /64 entero y podría
 * ir cambiando de dirección dentro de él para no llegar nunca al límite (#234). Una IPv4 escrita como IPv6
 * ({@code ::ffff:a.b.c.d}) cuenta como la IPv4.
 *
 * <p>Lo que no es una IP literal (no debería llegar: {@link ClientIpResolver} da la dirección de la conexión o una IP ya
 * validada) se devuelve tal cual, y nunca se consulta el DNS; también una IPv6 con zona ({@code fe80::1%eth0}), que
 * solo aparece en conexiones locales. Las otras formas de IPv4 dentro de IPv6 (la compatible {@code ::a.b.c.d}, NAT64)
 * cuentan por su /64 como cualquier IPv6. La IP nunca es {@code null}: la da la conexión.
 */
final class LimitKeys {

    /** Bytes del prefijo /64 de una IPv6. */
    private static final int PREFIX_BYTES = 8;

    private static final int BYTE_MASK = 0xff;

    private static final int BITS_PER_BYTE = 8;

    private LimitKeys() {
    }

    /** La clave del límite para la IP {@code ip}. */
    static String of(String ip) {
        if (!ClientIpResolver.isIpLiteral(ip)) {
            return ip;
        }
        InetAddress address;
        try {
            address = InetAddress.getByName(ip);
        } catch (UnknownHostException e) {
            return ip;
        }
        if (!(address instanceof Inet6Address)) {
            // Una IPv4, también la que llega escrita como IPv6 mapeada: Java ya la da como Inet4Address
            return address.getHostAddress();
        }
        byte[] bytes = address.getAddress();
        StringJoiner prefix = new StringJoiner(":", "", "::/64");
        for (int i = 0; i < PREFIX_BYTES; i += 2) {
            int hextet = (bytes[i] & BYTE_MASK) << BITS_PER_BYTE | bytes[i + 1] & BYTE_MASK;
            prefix.add(Integer.toHexString(hextet));
        }
        return prefix.toString();
    }
}
