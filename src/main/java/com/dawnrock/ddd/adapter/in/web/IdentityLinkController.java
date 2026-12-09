package com.dawnrock.ddd.adapter.in.web;

import java.time.Clock;
import java.time.Duration;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.core.AuthenticationException;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;

import com.dawnrock.ddd.adapter.in.ClientIpResolver;
import com.dawnrock.ddd.adapter.in.Durations;
import com.dawnrock.ddd.adapter.in.ErrorMessages;
import com.dawnrock.ddd.adapter.in.ExternalIdentityLinking;
import com.dawnrock.ddd.adapter.in.IdentityAlreadyLinkedException;
import com.dawnrock.ddd.adapter.in.LoginAttemptsProperties;
import com.dawnrock.ddd.adapter.in.PendingIdentity;
import com.dawnrock.ddd.adapter.in.PendingIdentityExpiredException;
import com.dawnrock.ddd.adapter.in.TooManyLoginAttemptsException;

/**
 * Vinculación de la identidad de Auth0 con el usuario local (#196, ADR 0024). Tras volver de Auth0 sin usuario
 * vinculado, el manejador de fallos guarda la {@link PendingIdentity} en la sesión y lleva aquí: el cliente escribe una
 * sola vez su usuario y su contraseña, y al vincularlos vuelve a Auth0, que ya tiene su sesión, para entrar. Sin
 * identidad pendiente, o caducada, lleva a {@code /login?link-expired}. Contrato:
 * {@code docs/contracts/auth0-web-login.md}.
 */
@Controller
public class IdentityLinkController {

    private static final String VIEW = "login-link";

    private static final String LINK_EXPIRED = "redirect:/login?link-expired";

    private final ExternalIdentityLinking linking;

    private final ClientIpResolver clientIpResolver;

    private final PendingIdentitySession pendingIdentities;

    /** Minutos del bloqueo por demasiados intentos, los mismos que dice el login: al menos 1. */
    private final long lockoutMinutes;

    private final ErrorMessages messages;

    /**
     * Crea el controlador y calcula los minutos del bloqueo que se dicen en el aviso del formulario.
     *
     * @param linking          vinculación de la identidad de Auth0 con el usuario local
     * @param clientIpResolver resuelve la IP de quien envía la petición
     * @param clock            proveedor del reloj con el que se caduca la identidad pendiente
     * @param loginAttempts    propiedades de los intentos de acceso y de su bloqueo
     * @param messages         textos para el usuario
     */
    public IdentityLinkController(ExternalIdentityLinking linking, ClientIpResolver clientIpResolver,
                                  ObjectProvider<Clock> clock, LoginAttemptsProperties loginAttempts,
                                  ErrorMessages messages) {
        this.messages = messages;
        Duration lockout = loginAttempts.lockout();
        long minutes = Durations.minutesRoundedUp(lockout);
        this.linking = linking;
        this.clientIpResolver = clientIpResolver;
        this.pendingIdentities = new PendingIdentitySession(clock);
        this.lockoutMinutes = minutes;
    }

    /**
     * Formulario vacío de la vinculación, para la plantilla.
     *
     * @return formulario sin usuario ni contraseña
     */
    @ModelAttribute("identityLinkForm")
    public IdentityLinkForm newForm() {
        return new IdentityLinkForm();
    }

    /**
     * Muestra el formulario de vinculación con el correo de la identidad pendiente. Sin identidad pendiente, o caducada,
     * redirige a la página de acceso con el aviso.
     *
     * @param session sesión donde está la identidad pendiente
     * @param model   modelo de la vista
     * @return nombre de la vista de vinculación, o la redirección a {@code /login?link-expired}
     */
    @GetMapping("/login/link")
    public String form(HttpSession session, Model model) {
        PendingIdentity pending = pendingIdentities.current(session);
        if (pending == null) {
            return LINK_EXPIRED;
        }
        model.addAttribute("email", pending.email());
        return VIEW;
    }

    /**
     * Vincula la identidad pendiente con el usuario y la contraseña del formulario. Si la vinculación se hace, vuelve a
     * Auth0 para entrar; si falla, vuelve al formulario con el aviso, sin revelar el estado de la cuenta.
     *
     * @param form    usuario y contraseña locales con los que se vincula
     * @param result  resultado de la validación del formulario
     * @param session sesión donde está la identidad pendiente
     * @param request petición HTTP, de donde sale la IP del cliente
     * @param model   modelo de la vista
     * @return nombre de la vista de vinculación, la redirección a {@code /login?link-expired} o a Auth0
     */
    @PostMapping("/login/link")
    public String link(@Validated @ModelAttribute("identityLinkForm") IdentityLinkForm form, BindingResult result,
                       HttpSession session, HttpServletRequest request, Model model) {
        PendingIdentity pending = pendingIdentities.current(session);
        if (pending == null) {
            return LINK_EXPIRED;
        }
        model.addAttribute("email", pending.email());
        if (result.hasErrors()) {
            return VIEW;
        }
        try {
            linking.link(pending, form.getUsername(), form.getPassword(), clientIpResolver.resolve(request));
        } catch (TooManyLoginAttemptsException e) {
            model.addAttribute("linkError", messages.text("error.login.too-many-attempts-minutes", lockoutMinutes));
            return VIEW;
        } catch (AuthenticationException e) {
            // Contraseña errónea o cuenta deshabilitada, bloqueada o caducada: el mismo aviso, como el login, para no
            // revelar el estado de una cuenta a quien no sabe su contraseña
            model.addAttribute("linkError", messages.text("error.login.bad-credentials"));
            return VIEW;
        } catch (IdentityAlreadyLinkedException e) {
            model.addAttribute("linkError", messages.text("error.link.username-already-linked"));
            return VIEW;
        } catch (PendingIdentityExpiredException e) {
            // La identidad pendiente caducó mientras el cliente escribía
            pendingIdentities.remove(session);
            return LINK_EXPIRED;
        }
        pendingIdentities.remove(session);
        // Auth0 conserva su sesión: el viaje de ida y vuelta es silencioso y ahora encuentra la vinculación
        return "redirect:/oauth2/authorization/auth0";
    }
}
