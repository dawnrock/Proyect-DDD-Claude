package com.dawnrock.ddd.adapter.in;

import java.util.regex.Pattern;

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
 * {@value #MAX_REASON_LENGTH} caracteres, para que nadie pueda falsear líneas del log. Lo crea {@link SecuritySupport}.
 */
@Slf4j(topic = "security")
public class SecurityEvents {

    static final int MAX_REASON_LENGTH = 64;
    private static final Pattern UNSAFE = Pattern.compile("[^A-Za-z0-9._-]");
    private static final String NO_REASON = "-";

    private final OriginPseudonym origins;

    public SecurityEvents(OriginPseudonym origins) {
        this.origins = origins;
    }

    /**
     * Registra un evento de seguridad.
     *
     * @param type   el tipo de evento
     * @param ip     la IP del cliente (la da {@link ClientIpResolver}); solo se escribe su seudónimo
     * @param reason el motivo: una constante o un código, nunca un dato de nadie
     */
    public void record(SecurityEvent type, String ip, String reason) {
        log.warn("event={} origin={} reason={}", type.name(), origins.of(ip), clean(reason));
    }

    private static String clean(String reason) {
        if (reason == null || reason.isBlank()) {
            return NO_REASON;
        }
        String safe = UNSAFE.matcher(reason).replaceAll("_");
        return safe.length() > MAX_REASON_LENGTH ? safe.substring(0, MAX_REASON_LENGTH) : safe;
    }
}
