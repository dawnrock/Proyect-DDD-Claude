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
import com.dawnrock.ddd.application.TargetAccountNotFoundException;
import com.dawnrock.ddd.application.TransferCommand;
import com.dawnrock.ddd.application.TransferSummary;
import com.dawnrock.ddd.domain.model.DomainException;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/**
 * Transferencia desde el detalle de la cuenta de origen (#177). Un IBAN de destino que no existe es un error del
 * formulario; una cuenta de origen ajena, un 404 (ADR 0008). Una transferencia rechazada por el saldo se avisa como
 * rechazo. Con htmx responde el panel; sin htmx, Post/Redirect/Get (#125).
 */
@Controller
@RequiredArgsConstructor
public class TransferWebController {

    private final MoneyMovementCommands movements;

    private final WebFormat fmt;

    private final AccountDetailView detailView;

    private final ErrorMessages messages;

    private final OperationRateLimitGuard rateLimit;

    /**
     * Transfiere un importe desde la cuenta de origen a la cuenta de destino (IBAN del formulario). Un destino inexistente
     * se avisa en el formulario; una transferencia rechazada por el saldo se avisa como rechazo. Si el formulario o el
     * dominio la rechazan, vuelve a pintar el detalle con el error.
     *
     * @param id             identificador de la cuenta de origen
     * @param form           IBAN de destino, importe y divisa de la transferencia
     * @param result         resultado de la validación del formulario
     * @param model          modelo de la vista
     * @param redirect       atributos de la redirección
     * @param authentication identidad de quien transfiere
     * @param htmx           {@code true} si la petición llega desde htmx
     * @return nombre de la vista del detalle, o la redirección a ella con el aviso
     */
    @PostMapping("/accounts/{id}/transfers")
    public String transfer(@PathVariable UUID id, @Valid @ModelAttribute("transferForm") TransferForm form,
                           BindingResult result, Model model, RedirectAttributes redirect, Authentication authentication,
                           @RequestHeader(name = HtmxLoginRedirect.HX_REQUEST, defaultValue = "false") boolean htmx) {
        Caller caller = CurrentCaller.from(authentication);
        try {
            rateLimit.check(authentication.getName());
        } catch (TooManyOperationsException e) {
            result.reject("tooManyOperations",
                    messages.text("error.operation.too-many-minutes", Durations.minutesRoundedUp(e.retryAfter())));
        }
        TransferCommand command = result.hasErrors() ? null : toCommand(id, form, result);
        if (command != null) {
            try {
                TransferSummary transfer = movements.transfer(caller, command);
                String amount = fmt.money(transfer.amount(), transfer.currency());
                String target = fmt.maskedIban(transfer.targetAccountNumber());
                if (transfer.rejected()) {
                    return detailView.notice(id, htmx, AccountDetailView.REJECTION,
                            messages.text("notice.transfer.rejected", amount, target), caller, model, redirect);
                }
                return detailView.notice(id, htmx, AccountDetailView.MESSAGE,
                        messages.text("notice.transfer.approved", amount, target), caller, model, redirect);
            } catch (TargetAccountNotFoundException e) {
                // El IBAN de destino lo ha escrito el usuario: se avisa en el formulario, no con la página 404.
                // Va antes que cualquier NotFoundException: una cuenta de origen inexistente o ajena sí es 404.
                result.rejectValue("targetAccountNumber", "notFound", messages.of(e));
            } catch (DomainException | IllegalArgumentException e) {
                result.reject("domain", messages.of(e));
            }
        }
        return detailView.render(id, caller, model, htmx);
    }

    /** El command, o {@code null} con el error en el formulario si lo rechaza (red de seguridad de la validación). */
    private TransferCommand toCommand(UUID id, TransferForm form, BindingResult result) {
        try {
            // Sin divisa en el formulario, el command usa EUR
            return new TransferCommand(id, form.getTargetAccountNumber(), form.getAmount(), form.getCurrency());
        } catch (IllegalArgumentException e) {
            result.reject("invalid", messages.of(e));
            return null;
        }
    }
}
