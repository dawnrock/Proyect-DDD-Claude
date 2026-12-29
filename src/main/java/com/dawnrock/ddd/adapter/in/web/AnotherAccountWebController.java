package com.dawnrock.ddd.adapter.in.web;

import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.dawnrock.ddd.adapter.in.CurrentCaller;
import com.dawnrock.ddd.adapter.in.Durations;
import com.dawnrock.ddd.adapter.in.ErrorMessages;
import com.dawnrock.ddd.adapter.in.OperationRateLimitGuard;
import com.dawnrock.ddd.adapter.in.TooManyOperationsException;
import com.dawnrock.ddd.application.AccountOpeningCommands;
import com.dawnrock.ddd.application.AccountSummary;
import com.dawnrock.ddd.application.Caller;
import com.dawnrock.ddd.application.NotACustomerException;
import com.dawnrock.ddd.application.OpenAnotherAccountCommand;
import com.dawnrock.ddd.domain.model.DomainException;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/**
 * Otra cuenta para el cliente que la pide, indicando solo el depósito (#103, #177): el titular sale de sus datos de
 * cliente. Quien no es cliente, también el administrador, recibe la página 403.
 */
@Controller
@RequiredArgsConstructor
public class AnotherAccountWebController {

    private static final String ANOTHER_VIEW = "accounts/another";

    private final AccountOpeningCommands commands;

    private final AccountDetailView detailView;

    private final ErrorMessages messages;

    private final OperationRateLimitGuard rateLimit;

    /**
     * Muestra el formulario para abrir otra cuenta al cliente que la pide. Si quien pide no es cliente, lanza
     * {@link NotACustomerException}.
     *
     * @param model          modelo de la vista
     * @param authentication identidad de quien pide el formulario
     * @return nombre de la vista del formulario
     */
    @GetMapping("/accounts/another")
    public String anotherAccountForm(Model model, Authentication authentication) {
        Caller caller = CurrentCaller.from(authentication);
        if (!detailView.isCustomer(caller)) {
            throw new NotACustomerException(caller.username());
        }
        model.addAttribute("form", new AnotherAccountForm());
        model.addAttribute("currencies", AccountDetailView.CURRENCIES);
        return ANOTHER_VIEW;
    }

    /**
     * Abre otra cuenta para el cliente que la pide, con el depósito y la divisa del formulario. Si el formulario o el
     * dominio la rechazan, vuelve al formulario con el error; si la abre, redirige a su detalle. El administrador no
     * puede abrirla: lanza {@link NotACustomerException}.
     *
     * @param form           ingreso inicial y divisa de la nueva cuenta
     * @param result         resultado de la validación del formulario
     * @param model          modelo de la vista
     * @param redirect       atributos de la redirección
     * @param authentication identidad de quien abre la cuenta
     * @return nombre de la vista del formulario, o la redirección al detalle de la cuenta abierta
     */
    @PostMapping("/accounts/another")
    public String openAnotherAccount(@Valid @ModelAttribute("form") AnotherAccountForm form, BindingResult result,
                                     Model model, RedirectAttributes redirect, Authentication authentication) {
        Caller caller = CurrentCaller.from(authentication);
        if (caller.admin()) {
            throw new NotACustomerException(caller.username());
        }
        try {
            rateLimit.check(authentication.getName());
        } catch (TooManyOperationsException e) {
            result.reject("tooManyOperations",
                    messages.text("error.operation.too-many-minutes", Durations.minutesRoundedUp(e.retryAfter())));
        }
        OpenAnotherAccountCommand command = result.hasErrors() ? null : toCommand(form, result);
        if (command != null) {
            try {
                AccountSummary account = commands.openAnotherAccount(caller, command);
                redirect.addFlashAttribute(AccountDetailView.MESSAGE,
                        messages.text("notice.another-account.opened", account.accountNumber()));
                return AccountDetailView.redirectToDetail(account.id());
            } catch (DomainException e) {
                result.reject("domain", messages.of(e));
            }
        }
        model.addAttribute("currencies", AccountDetailView.CURRENCIES);
        return ANOTHER_VIEW;
    }

    /** El command, o {@code null} con el error en el formulario si lo rechaza (red de seguridad de la validación). */
    private OpenAnotherAccountCommand toCommand(AnotherAccountForm form, BindingResult result) {
        try {
            return new OpenAnotherAccountCommand(form.getInitialDeposit(), form.getCurrency());
        } catch (IllegalArgumentException e) {
            result.reject("invalid", messages.of(e));
            return null;
        }
    }
}
