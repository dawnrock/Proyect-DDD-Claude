package com.dawnrock.ddd.application;

import java.util.Objects;
import java.util.UUID;

/** Orden de ingresar en la cuenta el importe de una cotización vigente, al tipo cotizado (#257). */
public record ConvertedDepositCommand(UUID accountId, UUID quoteId) {

    public ConvertedDepositCommand {
        Objects.requireNonNull(accountId, "accountId");
        Objects.requireNonNull(quoteId, "quoteId");
    }
}
