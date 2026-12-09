package com.dawnrock.ddd.adapter.in.web;

import java.util.UUID;

import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.dawnrock.ddd.adapter.in.CurrentCaller;
import com.dawnrock.ddd.adapter.in.ErrorMessages;
import com.dawnrock.ddd.application.AccountOpeningCommands;
import com.dawnrock.ddd.application.AccountSummary;
import com.dawnrock.ddd.application.Caller;

import lombok.RequiredArgsConstructor;

/** Nuevo IBAN para una cuenta, desde su detalle (R32, #177). Solo un administrador; lo decide la aplicación. */
@Controller
@RequiredArgsConstructor
public class AccountNumberWebController {

    private final AccountOpeningCommands commands;

    private final AccountDetailView detailView;

    private final ErrorMessages messages;

    /**
     * Asigna a la cuenta otro IBAN de monA Bank y vuelve a su detalle con un aviso. Solo lo puede pedir un administrador,
     * y lo decide la aplicación.
     *
     * @param id             identificador de la cuenta
     * @param model          modelo de la vista
     * @param redirect       atributos de la redirección
     * @param authentication identidad de quien pide el cambio
     * @param htmx           {@code true} si la petición llega desde htmx
     * @return nombre de la vista del detalle, o la redirección a ella
     */
    @PostMapping("/accounts/{id}/account-number")
    public String regenerateAccountNumber(
            @PathVariable UUID id, Model model, RedirectAttributes redirect, Authentication authentication,
            @RequestHeader(name = HtmxLoginRedirect.HX_REQUEST, defaultValue = "false") boolean htmx) {
        Caller caller = CurrentCaller.from(authentication);
        AccountSummary account = commands.regenerateAccountNumber(caller, id);
        return detailView.notice(id, htmx, AccountDetailView.MESSAGE, messages.text("notice.account-number.regenerated", account.accountNumber()),
                caller, model, redirect);
    }
}
