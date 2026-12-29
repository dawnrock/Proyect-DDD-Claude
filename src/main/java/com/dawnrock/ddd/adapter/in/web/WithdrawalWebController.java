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
import com.dawnrock.ddd.application.MoneyMovementCommands;
import com.dawnrock.ddd.application.TransactionSummary;
import com.dawnrock.ddd.application.WithdrawCommand;
import com.dawnrock.ddd.domain.model.DomainException;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/**
 * Retirada desde el detalle de la cuenta (#177). Una retirada rechazada por el saldo no es un error: se avisa como
 * rechazo. Con htmx responde el panel; sin htmx, Post/Redirect/Get (#125).
 */
@Controller
@RequiredArgsConstructor
public class WithdrawalWebController {

    private final MoneyMovementCommands movements;

    private final WebFormat fmt;

    private final AccountDetailView detailView;

    private final ErrorMessages messages;

    private final OperationRateLimitGuard rateLimit;

    /**
     * Procesa una retirada desde el detalle de la cuenta. Una retirada rechazada por el saldo se muestra como aviso de
     * rechazo; un error de dominio, en el formulario.
     *
     * @param id             identificador de la cuenta
     * @param form           importe y divisa de la retirada
     * @param result         resultado de la validación del formulario
     * @param model          modelo de la vista
     * @param redirect       atributos para la redirección tras la retirada (Post/Redirect/Get)
     * @param authentication sesión del usuario que retira
     * @param htmx           {@code true} si la petición viene de htmx y solo se responde el panel
     * @return la vista del detalle de la cuenta o la redirección hacia ella
     */
    @PostMapping("/accounts/{id}/withdrawals")
    public String withdraw(@PathVariable UUID id, @Valid @ModelAttribute("withdrawalForm") MovementForm form,
                           BindingResult result, Model model, RedirectAttributes redirect, Authentication authentication,
                           @RequestHeader(name = HtmxLoginRedirect.HX_REQUEST, defaultValue = "false") boolean htmx) {
        Caller caller = CurrentCaller.from(authentication);
        try {
            rateLimit.check(authentication.getName());
        } catch (TooManyOperationsException e) {
            result.reject("tooManyOperations",
                    messages.text("error.operation.too-many-minutes", Durations.minutesRoundedUp(e.retryAfter())));
        }
        WithdrawCommand command = result.hasErrors() ? null : toCommand(id, form, result);
        if (command != null) {
            try {
                TransactionSummary withdrawal = movements.withdraw(caller, command);
                String amount = fmt.money(withdrawal.amount(), withdrawal.currency());
                if (withdrawal.rejected()) {
                    return detailView.notice(id, htmx, AccountDetailView.REJECTION,
                            messages.text("notice.withdrawal.rejected", amount), caller, model, redirect);
                }
                return detailView.notice(id, htmx, AccountDetailView.MESSAGE,
                        messages.text("notice.withdrawal.approved", amount), caller, model, redirect);
            } catch (DomainException e) {
                result.reject("domain", messages.of(e));
            }
        }
        return detailView.render(id, caller, model, htmx);
    }

    /** El command, o {@code null} con el error en el formulario si lo rechaza (red de seguridad de la validación). */
    private WithdrawCommand toCommand(UUID id, MovementForm form, BindingResult result) {
        try {
            return new WithdrawCommand(id, form.getAmount(), form.getCurrency());
        } catch (IllegalArgumentException e) {
            result.reject("invalid", messages.of(e));
            return null;
        }
    }
}
