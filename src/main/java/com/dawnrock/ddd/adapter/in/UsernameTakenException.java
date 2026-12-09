package com.dawnrock.ddd.adapter.in;

import java.util.List;

import com.dawnrock.ddd.domain.model.Translatable;

/**
 * El nombre de usuario elegido en el alta ya existe. No es una regla del dominio de cuentas (la identidad no llega a
 * {@code domain}): la lanza {@link CustomerRegistration} antes de abrir nada. La web vuelve al paso 2 del alta y la API
 * responde 422.
 */
public class UsernameTakenException extends RuntimeException implements Translatable {

    /** Nombre de usuario que ya existe. */
    private final String username;

    /**
     * Crea la excepción para ese nombre de usuario.
     *
     * @param username el nombre que ya existe
     */
    public UsernameTakenException(String username) {
        super("El usuario %s ya existe: elige otro".formatted(username));
        this.username = username;
    }

    @Override
    public String messageCode() {
        return "error.username.taken";
    }

    @Override
    public List<Object> messageArguments() {
        return List.of(username);
    }
}
