package com.dawnrock.ddd.application;

import java.math.BigDecimal;
import java.util.Objects;
import java.util.UUID;

/**
 * Orden de cotizar el ingreso de un importe en otra divisa (#257). Valida sus campos al construirse, antes de llegar al
 * dominio, como {@link DepositCommand}: divisa ISO 4217 válida e importe positivo después de redondear a sus decimales.
 * Que la divisa no sea la de la cuenta lo decide el dominio (R34), no este command.
 *
 * @param accountId cuenta en la que se quiere ingresar el importe
 * @param amount    importe en la divisa de origen
 * @param currency  código ISO 4217 de la divisa de origen; obligatorio (no hay divisa por defecto)
 */
public record QuoteDepositCommand(UUID accountId, BigDecimal amount, String currency) {

    /**
     * Valida que los campos estén presentes y que la divisa y el importe sean válidos.
     */
    public QuoteDepositCommand {
        Objects.requireNonNull(accountId, "accountId");
        Objects.requireNonNull(amount, "amount");
        Objects.requireNonNull(currency, "currency");
        CommandValidation.requireValidMovement(amount, currency);
    }
}
