package com.dawnrock.ddd.adapter.in.web;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.context.request.WebRequest;

import com.dawnrock.ddd.adapter.in.ForbiddenOperationEvents;
import com.dawnrock.ddd.application.NotFoundException;
import com.dawnrock.ddd.application.OperationNotAllowedException;

/**
 * Traduce los errores de la aplicación a las páginas de error de la web: «no existe» (incluida una cuenta ajena) a la
 * 404 y «no puedes hacer esto» a la 403. Una operación reservada que se rechaza deja además el evento de seguridad
 * {@code OPERATION_FORBIDDEN} (#232, ADR 0031).
 *
 * <p>Se acota con {@code basePackageClasses} y no con {@code annotations = Controller.class}: un
 * {@code @RestController} también es {@code @Controller} y este advice competiría con el de REST.
 */
@ControllerAdvice(basePackageClasses = WebExceptionHandler.class)
public class WebExceptionHandler {

    private final ForbiddenOperationEvents forbiddenEvents;

    public WebExceptionHandler(ForbiddenOperationEvents forbiddenEvents) {
        this.forbiddenEvents = forbiddenEvents;
    }

    @ExceptionHandler(NotFoundException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public String handleNotFound(Authentication authentication, Model model) {
        model.addAttribute(WebModelAdvice.CURRENT_USER, WebModelAdvice.usernameOf(authentication));
        model.addAttribute(WebModelAdvice.SHOW_GENERAL_LEDGER, WebModelAdvice.isAdministrator(authentication));
        return "error/404";
    }

    @ExceptionHandler(OperationNotAllowedException.class)
    @ResponseStatus(HttpStatus.FORBIDDEN)
    public String handleNotAllowed(OperationNotAllowedException exception, WebRequest request,
                                   Authentication authentication, Model model) {
        forbiddenEvents.recordIfForbidden(exception, request);
        model.addAttribute(WebModelAdvice.CURRENT_USER, WebModelAdvice.usernameOf(authentication));
        model.addAttribute(WebModelAdvice.SHOW_GENERAL_LEDGER, WebModelAdvice.isAdministrator(authentication));
        return "error/403";
    }
}
