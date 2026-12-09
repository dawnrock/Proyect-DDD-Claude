package com.dawnrock.ddd.adapter.in;

import java.util.ArrayList;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * Un despliegue público (perfil {@code prod}) no arranca si algún usuario configurado puede entrar con la contraseña de
 * demostración (#242, W16 del modelo de amenazas). Esa contraseña está en el README: con ella cualquiera entraría como
 * administrador en el modo local, o lo vincularía a su cuenta de Auth0 en el modo realista. Se comprueban los usuarios
 * de {@code app.security.users[*]} (con BCrypt, así que da igual la sal del hash) y el administrador de
 * {@code APP_ADMIN_PASSWORD}; los clientes que se dan de alta no tienen contraseña configurada. Sin {@code prod} (en
 * local y en los tests) no comprueba nada.
 *
 * <p>Límites conocidos: no mira los usuarios que ya están en la base de datos sin estar en la configuración (por ejemplo,
 * uno que se quitó de {@code APP_SECURITY_USERS_*}). Tampoco se ordena antes de {@code UserStore}, que puede haber
 * guardado ya los hashes configurados cuando falla: la aplicación no llega a servir peticiones, y la configuración
 * corregida los sobrescribe en el siguiente arranque.
 */
@Configuration(proxyBeanMethods = false)
@Profile("prod")
public final class DemoPasswordCheck {

    /** La contraseña de demostración del README, la de los hashes de {@code application-demo.properties}. */
    static final String DEMO_PASSWORD = "demo";

    /**
     * Comprueba que ningún usuario configurado, ni el administrador, tiene la contraseña de demostración.
     *
     * @param properties    usuarios configurados en {@code app.security.users}, con sus hashes
     * @param encoder       codificador con el que se comprueba cada hash
     * @param adminUsername nombre del administrador ({@code APP_ADMIN_USERNAME}), vacío si no se ha definido
     * @param adminPassword contraseña del administrador ({@code APP_ADMIN_PASSWORD}), en claro
     * @throws IllegalStateException si alguno de ellos puede entrar con la contraseña de demostración
     */
    public DemoPasswordCheck(SecurityUsersProperties properties, PasswordEncoder encoder,
                             @Value("${APP_ADMIN_USERNAME:}") String adminUsername,
                             @Value("${APP_ADMIN_PASSWORD:}") String adminPassword) {
        List<String> withDemoPassword = new ArrayList<>();
        for (SecurityUsersProperties.User user : properties.users()) {
            if (user.passwordHash() != null && encoder.matches(DEMO_PASSWORD, user.passwordHash())) {
                withDemoPassword.add(user.username());
            }
        }
        if (DEMO_PASSWORD.equals(adminPassword)) {
            withDemoPassword.add(adminUsername.isBlank() ? "APP_ADMIN_PASSWORD" : adminUsername);
        }
        if (!withDemoPassword.isEmpty()) {
            throw new IllegalStateException("Con el perfil prod no se arranca con la contraseña de demostración: la usan "
                    + withDemoPassword + ". Define sus hashes propios en APP_SECURITY_USERS_* (y no uses «demo» en "
                    + "APP_ADMIN_PASSWORD); ver docs/deploy/render.md");
        }
    }
}
