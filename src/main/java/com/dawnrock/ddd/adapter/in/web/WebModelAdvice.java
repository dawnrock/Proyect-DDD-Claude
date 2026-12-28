package com.dawnrock.ddd.adapter.in.web;

import org.springframework.boot.webmvc.error.ErrorController;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestAttribute;

/**
 * Datos comunes de todas las pantallas web: el usuario de la sesión y si es administrador, para la cabecera. Sin sesión
 * el usuario vale {@code null} y la cabecera no muestra el botón de cerrar sesión. Así no hace falta
 * {@code thymeleaf-extras-springsecurity} (ADR 0008).
 *
 * <p>Se acota con {@code basePackageClasses}, como {@link WebExceptionHandler}, para no tocar los controladores REST. Se
 * añade el controlador de errores de Spring Boot, que pinta las páginas 404, 4xx y 500 (#302).
 *
 * <p>Una petición que se rechaza antes de la cadena de seguridad (una dirección con caracteres no admitidos) no tiene
 * token CSRF, y sin él «Cerrar sesión» daría un 403: su página de error sale como si no hubiera sesión.
 */
@ControllerAdvice(basePackageClasses = WebModelAdvice.class, assignableTypes = ErrorController.class)
public class WebModelAdvice {

    /** Nombre del atributo del modelo que usa la cabecera. */
    public static final String CURRENT_USER = "currentUser";

    /** Nombre del atributo con el que la cabecera decide si muestra el enlace al libro mayor (solo administrador, #259). */
    public static final String SHOW_GENERAL_LEDGER = "showGeneralLedger";

    /** Atributo de la petición en el que Spring Security deja el token CSRF. */
    private static final String CSRF = "_csrf";

    private static final String ADMIN_AUTHORITY = "ROLE_ADMIN";

    /**
     * Indica a la cabecera si debe mostrar el enlace al libro mayor, que solo ve el administrador (#259).
     *
     * @param authentication sesión de la petición; puede ser {@code null}
     * @param csrf           token CSRF de la petición; {@code null} si se rechazó antes de la cadena de seguridad
     * @return {@code true} si la sesión es de administrador y la petición tiene token CSRF
     */
    @ModelAttribute(SHOW_GENERAL_LEDGER)
    public boolean showGeneralLedger(Authentication authentication,
                                     @RequestAttribute(name = CSRF, required = false) CsrfToken csrf) {
        return csrf != null && isAdministrator(authentication);
    }

    /**
     * Usuario de la sesión, para la cabecera.
     *
     * @param authentication sesión de la petición; puede ser {@code null}
     * @param csrf           token CSRF de la petición; {@code null} si se rechazó antes de la cadena de seguridad
     * @return el nombre de usuario, o {@code null} si no hay sesión o «Cerrar sesión» no funcionaría
     */
    @ModelAttribute(CURRENT_USER)
    public String currentUser(Authentication authentication,
                              @RequestAttribute(name = CSRF, required = false) CsrfToken csrf) {
        return csrf == null ? null : usernameOf(authentication);
    }

    /**
     * Si hay una sesión con el rol {@code ADMIN}. Como {@link #usernameOf}, {@link WebExceptionHandler} lo añade a mano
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
     * {@code @ModelAttribute} del advice: {@link WebExceptionHandler} lo añade con este método.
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
