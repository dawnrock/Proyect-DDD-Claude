package com.dawnrock.ddd.adapter.in.web;

import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.dawnrock.ddd.adapter.in.CurrentCaller;
import com.dawnrock.ddd.adapter.in.ErrorMessages;
import com.dawnrock.ddd.application.FailedEventCommands;

import lombok.RequiredArgsConstructor;

/**
 * «Reintentar todos» los eventos sin entregar (#298), solo para el administrador. Vuelve siempre al libro mayor
 * (Post/Redirect/Get) con un aviso de cuántos son; la entrega la hace el relé unos segundos después.
 */
@Controller
@RequiredArgsConstructor
public class FailedEventsWebController {

    private static final String LEDGER = "redirect:/bank/general-ledger";

    private final FailedEventCommands commands;

    private final ErrorMessages messages;

    /**
     * Vuelve a poner en la cola los eventos sin entregar.
     *
     * @param redirect       atributos de la redirección, donde va el aviso
     * @param authentication identidad del administrador que pide el reintento
     * @return redirección al libro mayor
     */
    @PostMapping("/bank/general-ledger/failed-events/retry")
    public String retry(RedirectAttributes redirect, Authentication authentication) {
        int requeued = commands.retryFailedEvents(CurrentCaller.from(authentication));
        redirect.addFlashAttribute(AccountDetailView.MESSAGE, requeued == 0
                ? messages.text("notice.failed-events.none")
                : messages.text("notice.failed-events.retried", requeued));
        return LEDGER;
    }
}
