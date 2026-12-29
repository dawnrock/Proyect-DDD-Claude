package com.dawnrock.ddd.adapter.in.web;

import java.time.Clock;
import java.time.Duration;
import java.time.temporal.ChronoUnit;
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
import com.dawnrock.ddd.application.ConversionSummary;
import com.dawnrock.ddd.application.ConvertedDepositCommand;
import com.dawnrock.ddd.application.CurrencyQuoteNotFoundException;
import com.dawnrock.ddd.application.CurrencyQuoteSummary;
import com.dawnrock.ddd.application.ForeignCurrencyDepositCommands;
import com.dawnrock.ddd.application.QuoteDepositCommand;
import com.dawnrock.ddd.application.TransactionSummary;
import com.dawnrock.ddd.domain.model.DomainException;
import com.dawnrock.ddd.domain.model.ExchangeRateUnavailableException;
import com.dawnrock.ddd.domain.model.InvalidValueException;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/**
 * Ingreso en otra divisa desde el detalle de la cuenta (#257): cotizar el cambio y aceptar la cotización. Un error del
 * formulario o de la cotización vuelve a pintar el detalle con el mensaje en el formulario; una cotización caducada,
 * usada o desconocida lo pinta con el mensaje en el panel y «Volver a cotizar». Con htmx responde el panel; sin htmx,
 * la página (200) al cotizar y Post/Redirect/Get al ingresar. El servidor decide siempre la caducidad (R35).
 */
@Controller
@RequiredArgsConstructor
public class CurrencyQuoteWebController {

    private static final String DEPOSIT_FORM = "depositForm";

    private final ForeignCurrencyDepositCommands foreign;

    private final WebFormat fmt;

    private final AccountDetailView detailView;

    private final ErrorMessages messages;

    private final Clock clock;

    private final OperationRateLimitGuard rateLimit;

    /**
     * Cotiza el cambio de una divisa a la de la cuenta. Un error del formulario o del dominio se muestra en el formulario;
     * si la cotización se emite, se pinta en el detalle con sus segundos de validez.
     *
     * @param id             identificador de la cuenta
     * @param form           importe y divisa que se quieren cambiar
     * @param result         resultado de la validación del formulario
     * @param model          modelo de la vista
     * @param authentication identidad de quien cotiza
     * @param htmx           {@code true} si la petición llega desde htmx
     * @return nombre de la vista del detalle
     */
    @PostMapping("/accounts/{id}/currency-quotes")
    public String quote(@PathVariable UUID id, @Valid @ModelAttribute(DEPOSIT_FORM) MovementForm form,
                        BindingResult result, Model model, Authentication authentication,
                        @RequestHeader(name = HtmxLoginRedirect.HX_REQUEST, defaultValue = "false") boolean htmx) {
        Caller caller = CurrentCaller.from(authentication);
        QuoteDepositCommand command = result.hasErrors() ? null : toCommand(id, form, result);
        if (command != null) {
            try {
                CurrencyQuoteSummary quote = foreign.quote(caller, command);
                model.addAttribute("quote", quote);
                model.addAttribute("quoteSeconds", remainingSeconds(quote));
            } catch (DomainException | ExchangeRateUnavailableException e) {
                result.reject("domain", messages.of(e));
            }
        }
        return detailView.render(id, caller, model, htmx);
    }

    /**
     * Acepta una cotización y hace el ingreso convertido en la cuenta. Si la cotización está caducada, usada o es
     * desconocida, o el dominio rechaza el ingreso, se muestra el error en el panel; si se acepta, vuelve al detalle con
     * el aviso.
     *
     * @param id             identificador de la cuenta
     * @param form           cotización que se acepta, con el importe y la divisa para repetirla
     * @param result         resultado de la validación del formulario
     * @param model          modelo de la vista
     * @param redirect       atributos de la redirección
     * @param authentication identidad de quien acepta la cotización
     * @param htmx           {@code true} si la petición llega desde htmx
     * @return nombre de la vista del detalle, o la redirección a ella con el aviso
     */
    @PostMapping("/accounts/{id}/converted-deposits")
    public String accept(@PathVariable UUID id, @Valid @ModelAttribute("quoteRetry") ConvertedDepositForm form,
                         BindingResult result, Model model, RedirectAttributes redirect, Authentication authentication,
                         @RequestHeader(name = HtmxLoginRedirect.HX_REQUEST, defaultValue = "false") boolean htmx) {
        Caller caller = CurrentCaller.from(authentication);
        try {
            rateLimit.check(authentication.getName());
        } catch (TooManyOperationsException e) {
            model.addAttribute("quoteError",
                    messages.text("error.operation.too-many-minutes", Durations.minutesRoundedUp(e.retryAfter())));
            return detailView.render(id, caller, model, htmx);
        }
        if (result.hasErrors()) {
            model.addAttribute("quoteError", messages.text("quote.invalid"));
        } else {
            try {
                TransactionSummary deposit = foreign.deposit(caller, new ConvertedDepositCommand(id, form.getQuoteId()));
                return detailView.notice(id, htmx, AccountDetailView.MESSAGE, notice(deposit), caller, model, redirect);
            } catch (DomainException | CurrencyQuoteNotFoundException e) {
                model.addAttribute("quoteError", messages.of(e));
            }
        }
        return detailView.render(id, caller, model, htmx);
    }

    private String notice(TransactionSummary deposit) {
        String deposited = fmt.money(deposit.amount(), deposit.currency());
        ConversionSummary conversion = deposit.conversion().orElse(null);
        if (conversion == null) {
            return messages.text("notice.deposit.approved", deposited);
        }
        return messages.text("notice.deposit.converted", deposited,
                fmt.money(conversion.originalAmount(), conversion.originalCurrency()), fmt.rate(conversion.appliedRate()));
    }

    /** Segundos que le quedan a la cotización según el reloj del servidor, hacia arriba y nunca negativos. */
    private long remainingSeconds(CurrencyQuoteSummary quote) {
        Duration left = Duration.between(clock.instant(), quote.expiresAt());
        if (left.isNegative()) {
            return 0;
        }
        Duration whole = left.truncatedTo(ChronoUnit.SECONDS);
        return whole.getSeconds() + (whole.equals(left) ? 0 : 1);
    }

    /** El command, o {@code null} con el error en el formulario si lo rechaza (red de seguridad de la validación). */
    private QuoteDepositCommand toCommand(UUID id, MovementForm form, BindingResult result) {
        try {
            return new QuoteDepositCommand(id, form.getAmount(), form.getCurrency());
        } catch (InvalidValueException e) {
            result.reject("invalid", messages.of(e));
            return null;
        }
    }
}
