package com.dawnrock.ddd.application;

import java.util.Objects;
import java.util.UUID;

/**
 * Orden de ingresar en la cuenta el importe de una cotización vigente, al tipo cotizado (#257).
 *
 * @param accountId cuenta en la que se ingresa el importe convertido
 * @param quoteId   cotización que se canjea
 */
public record ConvertedDepositCommand(UUID accountId, UUID quoteId) {

    /** Valida que la cuenta y la cotización estén presentes. */
    public ConvertedDepositCommand {
        Objects.requireNonNull(accountId, "accountId");
        Objects.requireNonNull(quoteId, "quoteId");
    }
}
