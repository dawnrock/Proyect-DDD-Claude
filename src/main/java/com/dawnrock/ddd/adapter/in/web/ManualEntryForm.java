package com.dawnrock.ddd.adapter.in.web;

import java.math.BigDecimal;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import lombok.Getter;
import lombok.Setter;

import com.dawnrock.ddd.application.PostManualEntryCommand;

/**
 * Formulario del asiento manual de dos líneas (#260): una cuenta al debe y otra al haber por el mismo importe en
 * euros, con un importe en divisa opcional que va en la línea de la posición en divisa, y el motivo. Valida el formato
 * como {@code ManualJournalEntryRequest} (REST); lo que depende de todo el asiento lo decide el dominio (R38, R43).
 */
@Getter
@Setter
public class ManualEntryForm {

    @NotBlank(message = "{validation.journal-entry.account}")
    private String debitAccount = "OPERATING_EXPENSES";

    @NotBlank(message = "{validation.journal-entry.account}")
    private String creditAccount = "CASH";

    @NotNull(message = "{validation.amount.required}")
    @Positive(message = "{validation.amount.positive}")
    private BigDecimal amount;

    private BigDecimal foreignAmount;

    private String foreignCurrency;

    @NotBlank(message = "{validation.journal-entry.reason}")
    @Size(max = PostManualEntryCommand.MAX_REASON_LENGTH, message = "{validation.journal-entry.reason}")
    private String reason;
}
