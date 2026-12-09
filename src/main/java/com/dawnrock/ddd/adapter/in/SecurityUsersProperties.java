package com.dawnrock.ddd.adapter.in;

import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Usuarios que pueden entrar en la aplicación ({@code app.security.users[*]}): nombre, contraseña cifrada con BCrypt y
 * rol ({@code ADMIN} o {@code USER}). El perfil {@code demo} los define en {@code application-demo.properties}; sin él
 * no hay ninguno, salvo el administrador de las variables de entorno (ver {@link SecuritySupport}).
 *
 * @param users usuarios configurados; si no hay ninguno, la lista queda vacía
 */
@ConfigurationProperties(prefix = "app.security")
public record SecurityUsersProperties(List<User> users) {

    /**
     * Copia la lista de usuarios para que no cambie después; sin lista, no hay usuarios.
     *
     * @param users usuarios configurados, o {@code null}
     */
    public SecurityUsersProperties {
        users = users == null ? List.of() : List.copyOf(users);
    }

    /**
     * Un usuario configurado; {@code passwordHash} es un hash BCrypt ({@code $2a$...}), nunca la contraseña.
     *
     * @param username     nombre con el que entra
     * @param passwordHash hash BCrypt de su contraseña
     * @param role         rol: {@code ADMIN} o {@code USER}
     */
    public record User(String username, String passwordHash, String role) {
    }
}
