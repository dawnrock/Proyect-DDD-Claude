package com.dawnrock.ddd.adapter.in.web;

import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

/**
 * Datos comunes de todas las pantallas web: el usuario de la sesión y si es administrador, para la cabecera. Sin sesión (o anónimo, como
 * en las páginas de error) vale {@code null} y la cabecera no muestra el botón de cerrar sesión. Así no hace falta
 * {@code thymeleaf-extras-springsecurity} (ADR 0008).
 *
 * <p>Se acota con {@code basePackageClasses}, como {@link WebExceptionHandler}, para no tocar los controladores REST.
 */
@ControllerAdvice(basePackageClasses = WebModelAdvice.class)
public class WebModelAdvice {

    /** Nombre del atributo del modelo que usa la cabecera. */
    public static final String CURRENT_USER = "currentUser";

    /** Nombre del atributo con el que la cabecera decide si muestra el enlace al libro mayor (solo administrador, #259). */
    public static final String SHOW_GENERAL_LEDGER = "showGeneralLedger";

    private static final String ADMIN_AUTHORITY = "ROLE_ADMIN";

    /**
     * Indica a la cabecera si debe mostrar el enlace al libro mayor, que solo ve el administrador (#259).
     *
     * @param authentication sesión de la petición; puede ser {@code null}
     * @return {@code true} si la sesión es de administrador
     */
    @ModelAttribute(SHOW_GENERAL_LEDGER)
    public boolean showGeneralLedger(Authentication authentication) {
        return isAdministrator(authentication);
    }

    /**
     * Usuario de la sesión, para la cabecera.
     *
     * @param authentication sesión de la petición; puede ser {@code null}
     * @return el nombre de usuario, o {@code null} si no hay sesión
     */
    @ModelAttribute(CURRENT_USER)
    public String currentUser(Authentication authentication) {
        return usernameOf(authentication);
    }

    /**
     * Si hay una sesión con el rol {@code ADMIN}. Como {@link #usernameOf}, las páginas de error lo añaden a mano
     * porque los {@code @ExceptionHandler} no reciben los {@code @ModelAttribute} del advice.
     *
     * @param authentication sesión de la petición; puede ser {@code null}
     * @return {@code true} si hay un usuario autenticado con el rol {@code ADMIN}
     */
    public static boolean isAdministrator(Authentication authentication) {
        return usernameOf(authentication) != null && authentication.getAuthorities().stream()
                .anyMatch(authority -> ADMIN_AUTHORITY.equals(authority.getAuthority()));
    }

    /**
     * El usuario de la sesión, o {@code null} si no hay. Los {@code @ExceptionHandler} no reciben los
     * {@code @ModelAttribute} del advice: las páginas de error lo añaden con este método.
     *
     * @param authentication sesión de la petición; puede ser {@code null}
     * @return el nombre del usuario, o {@code null} si no hay sesión o es anónima
     */
    public static String usernameOf(Authentication authentication) {
        if (authentication == null || authentication instanceof AnonymousAuthenticationToken
                || !authentication.isAuthenticated()) {
            return null;
        }
        return authentication.getName();
    }
}
