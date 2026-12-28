package com.dawnrock.ddd.adapter.in.web;

import java.util.List;

import org.springframework.stereotype.Component;
import org.springframework.ui.Model;

import com.dawnrock.ddd.application.Caller;
import com.dawnrock.ddd.application.FailedEventQueries;
import com.dawnrock.ddd.application.GeneralLedgerQueries;
import com.dawnrock.ddd.application.ManualLineCommand;

import lombok.RequiredArgsConstructor;

/**
 * Pinta la página del libro mayor (#259, #260): el resumen, los asientos manuales y el formulario de asentar. Lo
 * comparten el GET y el POST que vuelve con errores.
 */
@Component
@RequiredArgsConstructor
class GeneralLedgerPage {

    static final String VIEW = "bank/general-ledger";

    static final String FORM = "manualEntryForm";

    /** Divisas del importe en divisa de un asiento: las de la posición en divisa del banco. */
    static final List<String> FOREIGN_CURRENCIES = List.of("USD", "GBP", "CHF");

    private final GeneralLedgerQueries queries;

    private final FailedEventQueries failedEvents;

    String render(Caller caller, Model model) {
        model.addAttribute("ledger", queries.summary(caller));
        model.addAttribute("undelivered", failedEvents.failedEvents(caller));
        model.addAttribute("manualEntries", queries.manualEntries(caller));
        model.addAttribute("manualAccounts", ManualLineCommand.ACCOUNTS);
        model.addAttribute("foreignCurrencies", FOREIGN_CURRENCIES);
        if (!model.containsAttribute(FORM)) {
            model.addAttribute(FORM, new ManualEntryForm());
        }
        return VIEW;
    }
}
