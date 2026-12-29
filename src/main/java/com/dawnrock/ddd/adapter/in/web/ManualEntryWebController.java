package com.dawnrock.ddd.adapter.in.web;

import java.math.BigDecimal;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.dawnrock.ddd.adapter.in.CurrentCaller;
import com.dawnrock.ddd.adapter.in.Durations;
import com.dawnrock.ddd.adapter.in.ErrorMessages;
import com.dawnrock.ddd.adapter.in.OperationRateLimitGuard;
import com.dawnrock.ddd.adapter.in.TooManyOperationsException;
import com.dawnrock.ddd.application.Caller;
import com.dawnrock.ddd.application.GeneralLedgerCommands;
import com.dawnrock.ddd.application.ManualLineCommand;
import com.dawnrock.ddd.application.PostManualEntryCommand;
import com.dawnrock.ddd.application.ReverseEntryCommand;
import com.dawnrock.ddd.domain.model.DomainException;
import com.dawnrock.ddd.domain.model.InvalidValueException;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/**
 * Asientos manuales del libro mayor (#260): asentar uno de dos líneas y anularlo (R43, R44), solo para el
 * administrador. Un error del formulario o del dominio al asentar vuelve a pintar la página con el formulario relleno y
 * el mensaje; asentar o anular bien, o una anulación rechazada, redirigen al libro mayor con un aviso
 * (Post/Redirect/Get). Un asiento desconocido es la 404 y un llamante sin permiso la 403, de {@link WebExceptionHandler}.
 */
@Controller
@RequiredArgsConstructor
public class ManualEntryWebController {

    private static final String LEDGER = "redirect:/bank/general-ledger";

    private static final String FOREIGN_POSITION = "FOREIGN_CURRENCY_POSITION";

    private static final String DEBIT = "DEBIT";

    private static final String CREDIT = "CREDIT";

    private final GeneralLedgerCommands commands;

    private final GeneralLedgerPage page;

    private final ErrorMessages messages;

    private final OperationRateLimitGuard rateLimit;

    private final WebFormat fmt;

    /**
     * Asienta un asiento manual de dos líneas. Si las dos cuentas son la misma, o el formulario o el dominio lo rechazan,
     * vuelve a pintar la página con el error; si se asienta, redirige al libro mayor con el aviso.
     *
     * @param form           asiento de dos líneas tal como lo escribe el administrador
     * @param result         resultado de la validación del formulario
     * @param model          modelo de la vista
     * @param redirect       atributos de la redirección
     * @param authentication identidad del administrador que asienta
     * @return redirección al libro mayor, o nombre de la vista del libro mayor si se rechaza
     */
    @PostMapping("/bank/general-ledger/entries")
    public String post(@Valid @ModelAttribute(GeneralLedgerPage.FORM) ManualEntryForm form, BindingResult result,
                       Model model, RedirectAttributes redirect, Authentication authentication) {
        Caller caller = CurrentCaller.from(authentication);
        try {
            rateLimit.check(authentication.getName());
        } catch (TooManyOperationsException e) {
            result.reject("tooManyOperations",
                    messages.text("error.operation.too-many-minutes", Durations.minutesRoundedUp(e.retryAfter())));
        }
        if (!result.hasErrors() && form.getDebitAccount().equals(form.getCreditAccount())) {
            result.rejectValue("creditAccount", "same-account", messages.text("validation.manual-entry.same-account"));
        }
        if (!result.hasErrors()) {
            try {
                commands.post(caller, toCommand(form));
                redirect.addFlashAttribute(AccountDetailView.MESSAGE,
                        messages.text("notice.journal-entry.posted", fmt.money(form.getAmount(), "EUR")));
                return LEDGER;
            } catch (DomainException | InvalidValueException e) {
                result.reject("domain", messages.of(e));
            }
        }
        return page.render(caller, model);
    }

    /**
     * Anula un asiento manual con el motivo del formulario. Un error de validación o del dominio se muestra como rechazo;
     * en cualquier caso vuelve al libro mayor.
     *
     * @param id             identificador del asiento que se anula
     * @param form           motivo de la anulación
     * @param result         resultado de la validación del formulario
     * @param redirect       atributos de la redirección
     * @param authentication identidad del administrador que anula
     * @return redirección al libro mayor
     */
    @PostMapping("/bank/general-ledger/entries/{id}/reversal")
    public String reverse(@PathVariable UUID id, @Valid @ModelAttribute("reversalForm") ReversalForm form,
                          BindingResult result, RedirectAttributes redirect, Authentication authentication) {
        Caller caller = CurrentCaller.from(authentication);
        try {
            if (result.hasErrors()) {
                redirect.addFlashAttribute(AccountDetailView.REJECTION, result.getAllErrors().get(0).getDefaultMessage());
            } else {
                commands.reverse(caller, new ReverseEntryCommand(id, form.getReason()));
                redirect.addFlashAttribute(AccountDetailView.MESSAGE, messages.text("notice.journal-entry.reversed", id));
            }
        } catch (DomainException | InvalidValueException e) {
            redirect.addFlashAttribute(AccountDetailView.REJECTION, messages.of(e));
        }
        return LEDGER;
    }

    /**
     * El asiento de dos líneas del formulario. El importe en divisa va en la línea de la posición en divisa, del lado
     * que sea; si no hay posición, en la del debe, y es el dominio quien lo rechaza (R43).
     */
    private PostManualEntryCommand toCommand(ManualEntryForm form) {
        boolean foreignOnCredit = FOREIGN_POSITION.equals(form.getCreditAccount())
                && !FOREIGN_POSITION.equals(form.getDebitAccount());
        String currency = form.getForeignCurrency() == null || form.getForeignCurrency().isBlank()
                ? null : form.getForeignCurrency().strip().toUpperCase(Locale.ROOT);
        return PostManualEntryCommand.of(form.getReason(),
                line(form.getDebitAccount(), DEBIT, form, !foreignOnCredit, currency),
                line(form.getCreditAccount(), CREDIT, form, foreignOnCredit, currency));
    }

    private static ManualLineCommand line(String account, String side, ManualEntryForm form, boolean foreign,
                                          String currency) {
        BigDecimal foreignAmount = foreign ? form.getForeignAmount() : null;
        return new ManualLineCommand(account, side, form.getAmount(), Optional.ofNullable(foreignAmount),
                foreign ? Optional.ofNullable(currency) : Optional.empty());
    }
}
