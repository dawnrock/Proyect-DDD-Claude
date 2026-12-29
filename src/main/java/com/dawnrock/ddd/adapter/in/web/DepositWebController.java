package com.dawnrock.ddd.adapter.in.web;

import java.util.UUID;

import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.dawnrock.ddd.adapter.in.CurrentCaller;
import com.dawnrock.ddd.adapter.in.Durations;
import com.dawnrock.ddd.adapter.in.ErrorMessages;
import com.dawnrock.ddd.adapter.in.OperationRateLimitGuard;
import com.dawnrock.ddd.adapter.in.TooManyOperationsException;
import com.dawnrock.ddd.application.Caller;
import com.dawnrock.ddd.application.DepositCommand;
import com.dawnrock.ddd.application.MoneyMovementCommands;
import com.dawnrock.ddd.application.TransactionSummary;
import com.dawnrock.ddd.domain.model.DomainException;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/**
 * Ingreso desde el detalle de la cuenta (#177). Con htmx responde el panel con el aviso; sin htmx, Post/Redirect/Get
 * (#125). Un error del formulario o del dominio vuelve a pintar el detalle con el mensaje en el formulario.
 */
@Controller
@RequiredArgsConstructor
public class DepositWebController {

    private final MoneyMovementCommands movements;

    private final WebFormat fmt;

    private final AccountDetailView detailView;

    private final ErrorMessages messages;

    private final OperationRateLimitGuard rateLimit;

    /**
     * Ingresa un importe en la cuenta. Si se aprueba, muestra el aviso; si el formulario o el dominio lo rechazan, vuelve
     * a pintar el detalle con el error.
     *
     * @param id             identificador de la cuenta
     * @param form           importe y divisa del ingreso
     * @param result         resultado de la validación del formulario
     * @param model          modelo de la vista
     * @param redirect       atributos de la redirección
     * @param authentication identidad de quien ingresa
     * @param htmx           {@code true} si la petición llega desde htmx
     * @return nombre de la vista del detalle, o la redirección a ella con el aviso
     */
    @PostMapping("/accounts/{id}/deposits")
    public String deposit(@PathVariable UUID id, @Valid @ModelAttribute("depositForm") MovementForm form,
                          BindingResult result, Model model, RedirectAttributes redirect, Authentication authentication,
                          @RequestHeader(name = HtmxLoginRedirect.HX_REQUEST, defaultValue = "false") boolean htmx) {
        Caller caller = CurrentCaller.from(authentication);
        try {
            rateLimit.check(authentication.getName());
        } catch (TooManyOperationsException e) {
            result.reject("tooManyOperations",
                    messages.text("error.operation.too-many-minutes", Durations.minutesRoundedUp(e.retryAfter())));
        }
        DepositCommand command = result.hasErrors() ? null : toCommand(id, form, result);
        if (command != null) {
            try {
                TransactionSummary deposit = movements.deposit(caller, command);
                return detailView.notice(id, htmx, AccountDetailView.MESSAGE,
                        messages.text("notice.deposit.approved", fmt.money(deposit.amount(), deposit.currency())),
                        caller, model, redirect);
            } catch (DomainException e) {
                result.reject("domain", messages.of(e));
            }
        }
        return detailView.render(id, caller, model, htmx);
    }

    /** El command, o {@code null} con el error en el formulario si lo rechaza (red de seguridad de la validación). */
    private DepositCommand toCommand(UUID id, MovementForm form, BindingResult result) {
        try {
            return new DepositCommand(id, form.getAmount(), form.getCurrency());
        } catch (IllegalArgumentException e) {
            result.reject("invalid", messages.of(e));
            return null;
        }
    }
}
