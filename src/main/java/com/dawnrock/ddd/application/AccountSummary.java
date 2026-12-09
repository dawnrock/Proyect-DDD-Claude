package com.dawnrock.ddd.application;

import java.math.BigDecimal;
import java.util.Objects;
import java.util.UUID;

/**
 * Resumen de una cuenta para listados y para la respuesta de abrir cuenta.
 *
 * @param id            identificador de la cuenta
 * @param accountNumber IBAN normalizado: sin espacios y en mayúsculas
 * @param holderName    nombre del titular
 * @param segment       {@code RETAIL} o {@code HIGH_NET_WORTH}: el segmento que decidió la factoría (#18)
 * @param balance       saldo de la cuenta, en su divisa
 * @param currency      divisa de la cuenta, código ISO 4217
 */
public record AccountSummary(UUID id, String accountNumber, String holderName, String segment, BigDecimal balance,
                             String currency) {

    /** Valida que todos los componentes estén presentes. */
    public AccountSummary {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(accountNumber, "accountNumber");
        Objects.requireNonNull(holderName, "holderName");
        Objects.requireNonNull(segment, "segment");
        Objects.requireNonNull(balance, "balance");
        Objects.requireNonNull(currency, "currency");
    }
}
