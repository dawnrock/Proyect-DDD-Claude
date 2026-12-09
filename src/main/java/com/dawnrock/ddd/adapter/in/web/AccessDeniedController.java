package com.dawnrock.ddd.adapter.in.web;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Página 403. Spring Security reenvía aquí (conservando el método de la petición) cuando un usuario sin el rol
 * pide una ruta restringida, por eso acepta cualquier método.
 */
@Controller
public class AccessDeniedController {

    /**
     * Devuelve la vista de la página de acceso denegado.
     *
     * @return nombre de la vista {@code error/403}
     */
    @RequestMapping("/error/403")
    @ResponseStatus(HttpStatus.FORBIDDEN)
    public String forbidden() {
        return "error/403";
    }
}
