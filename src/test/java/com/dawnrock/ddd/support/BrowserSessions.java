package com.dawnrock.ddd.support;

import java.net.CookieManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Un navegador para los tests de extremo a extremo de la web: guarda las cookies, inicia la sesión en el formulario de
 * acceso y lee el token CSRF de una página para enviar formularios.
 */
public final class BrowserSessions {

    private static final Pattern CSRF = Pattern.compile("name=\"_csrf\" value=\"([^\"]+)\"");

    private BrowserSessions() {
    }

    /** Un navegador con la sesión de {@code username} iniciada en el formulario de acceso. */
    public static HttpClient signedIn(String baseUrl, String username, String password) throws Exception {
        HttpClient browser = HttpClient.newBuilder().cookieHandler(new CookieManager()).build();
        String token = csrfToken(browser, baseUrl, "/login?form");
        browser.send(HttpRequest.newBuilder(URI.create(baseUrl + "/login"))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString("username=%s&password=%s&_csrf=%s"
                        .formatted(username, password, token)))
                .build(), HttpResponse.BodyHandlers.ofString());
        return browser;
    }

    /** El token CSRF del primer formulario de la página {@code path}. */
    public static String csrfToken(HttpClient browser, String baseUrl, String path) throws Exception {
        String page = browser.send(HttpRequest.newBuilder(URI.create(baseUrl + path)).GET().build(),
                HttpResponse.BodyHandlers.ofString()).body();
        Matcher csrf = CSRF.matcher(page);
        if (!csrf.find()) {
            throw new IllegalStateException("La página " + path + " no tiene token CSRF");
        }
        return csrf.group(1);
    }
}
