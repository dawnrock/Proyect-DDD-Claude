package com.dawnrock.ddd.adapter.in;

import java.util.Optional;

/**
 * Las Content-Security-Policy de la aplicación (#206, ADR 0025), como texto para la cabecera. Vive en la raíz de
 * {@code adapter.in}, con el resto del soporte de seguridad, porque la usan las dos cadenas (la web y la API).
 *
 * <ul>
 *   <li>{@link #web}: solo recursos propios; el único script en línea permitido es el que lleva el nonce de la petición
 *       (el import map del login). {@code data:} en imágenes porque el CSS de Bootstrap dibuja iconos como SVG
 *       {@code data:}. {@code form-action} incluye Auth0 porque Chromium también la aplica a la redirección que sigue
 *       a un formulario (cerrar sesión y el alta con Auth0 terminan en el tenant).</li>
 *   <li>{@link #apiDocs}: Swagger UI se carga de jsDelivr (solo su versión fija), pinta estilos en línea y, con
 *       Auth0, pide el token al tenant (PKCE).</li>
 *   <li>{@link #api}: la API solo devuelve JSON: no carga nada ni se puede enmarcar (OWASP REST Security Cheat
 *       Sheet).</li>
 * </ul>
 */
public final class ContentSecurityPolicies {

    /** {@code Permissions-Policy} de las dos cadenas: la aplicación no usa cámara, micrófono, ubicación ni pagos. */
    public static final String PERMISSIONS_POLICY = "camera=(), microphone=(), geolocation=(), payment=()";

    /**
     * De jsDelivr solo la versión fija de Swagger UI (#111), la misma que index.html carga con SRI: un script de otro
     * paquete de npm no pasaría la CSP. Al actualizar Swagger UI se cambian las dos.
     */
    private static final String SWAGGER_UI_DIST = "https://cdn.jsdelivr.net/npm/swagger-ui-dist@5.34.1/";

    private ContentSecurityPolicies() {
    }

    /**
     * Política de la cadena web (páginas y login): solo recursos propios, y un único script en línea con el nonce de la
     * petición.
     *
     * @param nonce       el nonce de esta petición ({@code CspNonce})
     * @param auth0Origin el origen de Auth0 ({@code https://<dominio>}), si está configurado
     * @return la política como texto para la cabecera {@code Content-Security-Policy}
     */
    public static String web(String nonce, Optional<String> auth0Origin) {
        return "default-src 'self'; script-src 'self' 'nonce-" + nonce + "'; style-src 'self'; img-src 'self' data:; "
                + "font-src 'self'; connect-src 'self'; object-src 'none'; base-uri 'none'; frame-ancestors 'self'; "
                + "form-action 'self'" + auth0Origin.map(origin -> " " + origin).orElse("");
    }

    /**
     * Política de la página de Swagger UI: carga sus recursos de jsDelivr y, con Auth0, pide el token al tenant.
     *
     * @param auth0Origin el origen de Auth0 ({@code https://<dominio>}), si está configurado
     * @return la política como texto para la cabecera {@code Content-Security-Policy}
     */
    public static String apiDocs(Optional<String> auth0Origin) {
        return "default-src 'self'; script-src 'self' " + SWAGGER_UI_DIST + "; style-src 'self' " + SWAGGER_UI_DIST
                + " 'unsafe-inline'; img-src 'self' data:; connect-src 'self'"
                + auth0Origin.map(origin -> " " + origin).orElse("")
                + "; object-src 'none'; base-uri 'none'; frame-ancestors 'none'";
    }

    /**
     * Política de la API: solo devuelve JSON, así que no carga nada ni se puede enmarcar.
     *
     * @return la política como texto para la cabecera {@code Content-Security-Policy}
     */
    public static String api() {
        return "default-src 'none'; frame-ancestors 'none'";
    }
}
