package com.dawnrock.ddd.adapter.in.rest;

import jakarta.validation.constraints.NotBlank;

/**
 * Cuerpo de {@code POST /api/auth/token} (#122): las credenciales de un usuario. Es un {@code record} por la misma
 * razón que {@link OpenAccountRequest}. La contraseña solo viaja aquí, nunca en las demás peticiones de la API.
 *
 * @param username nombre de usuario
 * @param password contraseña del usuario
 */
public record TokenRequest(
        @NotBlank(message = "{validation.username.required}")
        String username,

        @NotBlank(message = "{validation.password.required}")
        String password) {

    /** Sin la contraseña, para que no acabe en un log. */
    @Override
    public String toString() {
        return "TokenRequest[username=%s]".formatted(username);
    }
}
