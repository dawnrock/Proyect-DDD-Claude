package com.dawnrock.ddd.adapter.in.web;

import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import com.dawnrock.ddd.adapter.in.CurrentCaller;

import lombok.RequiredArgsConstructor;

/**
 * Libro mayor (#259, R41): los totales por divisa y el total del libro, y los asientos manuales (#260), solo para el
 * administrador. La cadena de seguridad filtra {@code /bank/**}; si el servicio rechaza al llamante,
 * {@link WebExceptionHandler} pinta la 403.
 */
@Controller
@RequiredArgsConstructor
public class GeneralLedgerWebController {

    private final GeneralLedgerPage page;

    @GetMapping("/bank/general-ledger")
    public String generalLedger(Authentication authentication, Model model) {
        return page.render(CurrentCaller.from(authentication), model);
    }
}
