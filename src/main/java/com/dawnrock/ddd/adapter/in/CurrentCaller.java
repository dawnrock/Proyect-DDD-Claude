package com.dawnrock.ddd.adapter.in;

import org.springframework.security.core.Authentication;

import com.dawnrock.ddd.application.Caller;

/**
 * Convierte la autenticación de Spring Security en el {@link Caller} de la aplicación: el usuario y si tiene el rol
 * {@code ADMIN}. Lo usan los controladores web y REST (vive en la raíz de {@code presentation} para que los dos canales
 * lo compartan sin conocerse, regla D5).
 */
public final class CurrentCaller {

    private static final String ADMIN_AUTHORITY = "ROLE_ADMIN";

    private CurrentCaller() {
    }

    /**
     * Obtiene el {@link Caller} de la petición: el nombre del usuario autenticado y si tiene el rol de administrador.
     *
     * @param authentication autenticación de la petición, tal como la deja Spring Security
     * @return el {@link Caller} con el nombre del usuario y su rol de administrador
     * @throws IllegalStateException si no hay nadie autenticado (las cadenas de seguridad lo impiden antes)
     */
    public static Caller from(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()) {
            throw new IllegalStateException("No hay ningún usuario autenticado");
        }
        boolean admin = authentication.getAuthorities().stream()
                .anyMatch(authority -> ADMIN_AUTHORITY.equals(authority.getAuthority()));
        return new Caller(authentication.getName(), admin);
    }
}
