package com.dawnrock.ddd.adapter.in.web;

import java.util.List;

import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.dawnrock.ddd.adapter.in.CurrentCaller;
import com.dawnrock.ddd.adapter.in.ErrorMessages;
import com.dawnrock.ddd.application.CurrencyRevaluation;
import com.dawnrock.ddd.application.RevaluationCommands;
import com.dawnrock.ddd.application.RevaluationResult;
import com.dawnrock.ddd.domain.model.ExchangeRateUnavailableException;

import lombok.RequiredArgsConstructor;

/**
 * «Revalorizar ahora» (#261): una pasada de revalorización de la posición en divisa, solo para el administrador. Vuelve
 * siempre al libro mayor (Post/Redirect/Get) con un aviso del resultado; las divisas sin tipo, en un aviso aparte, y un
 * proveedor de tipos caído, como error. Un llamante sin permiso es la 403, de {@link WebExceptionHandler}.
 */
@Controller
@RequiredArgsConstructor
public class RevaluationWebController {

    static final String NO_RATE = "noRate";

    private static final String LEDGER = "redirect:/bank/general-ledger";

    private final RevaluationCommands commands;

    private final ErrorMessages messages;

    /**
     * Revaloriza la posición en divisa a los tipos del día. Avisa de las divisas sin tipo y del resultado; si el proveedor
     * de tipos no responde, avisa del rechazo. Siempre vuelve al libro mayor.
     *
     * @param redirect       atributos de la redirección, donde van los avisos
     * @param authentication identidad del administrador que pide la revalorización
     * @return redirección al libro mayor
     */
    @PostMapping("/bank/general-ledger/revaluations")
    public String revalue(RedirectAttributes redirect, Authentication authentication) {
        try {
            RevaluationResult result = commands.revalue(CurrentCaller.from(authentication));
            List<String> withoutRate = result.currencies().stream()
                    .filter(currency -> CurrencyRevaluation.NO_RATE.equals(currency.status()))
                    .map(CurrencyRevaluation::currency).toList();
            if (!withoutRate.isEmpty()) {
                redirect.addFlashAttribute(NO_RATE, messages.text("notice.revaluation.no-rate", String.join(", ", withoutRate)));
            }
            if (result.booked() > 0) {
                redirect.addFlashAttribute(AccountDetailView.MESSAGE, messages.text("notice.revaluation.booked", result.booked()));
            } else if (result.currencies().isEmpty()) {
                redirect.addFlashAttribute(AccountDetailView.MESSAGE, messages.text("notice.revaluation.no-position"));
            } else if (withoutRate.size() < result.currencies().size()) {
                redirect.addFlashAttribute(AccountDetailView.MESSAGE, messages.text("notice.revaluation.unchanged"));
            }
        } catch (ExchangeRateUnavailableException e) {
            redirect.addFlashAttribute(AccountDetailView.REJECTION, messages.of(e));
        }
        return LEDGER;
    }
}
