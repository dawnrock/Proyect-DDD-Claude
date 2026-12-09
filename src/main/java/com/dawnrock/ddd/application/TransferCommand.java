package com.dawnrock.ddd.application;

import java.math.BigDecimal;
import java.util.Objects;
import java.util.UUID;

import com.dawnrock.ddd.domain.model.InvalidValueException;

/**
 * Orden de transferir un importe de una cuenta de origen a una de destino. Contratos:
 * {@code docs/contracts/money-transfers.md} y {@code docs/contracts/login-roles.md}.
 *
 * <p>Que origen y destino sean la misma cuenta es una regla de negocio (R17), no de formato: la comprueba el dominio,
 * no este command.
 *
 * @param sourceAccountId     cuenta de la que sale el importe
 * @param targetAccountNumber destino por número de cuenta (IBAN español, con o sin espacios, en mayúsculas o
 *                            minúsculas). Así un cliente transfiere a otra cuenta sin ver la lista de cuentas de los
 *                            demás
 * @param amount              importe a transferir, en la divisa indicada
 * @param currency           código ISO 4217 ({@code EUR} si es {@code null})
 */
public record TransferCommand(UUID sourceAccountId, String targetAccountNumber, BigDecimal amount, String currency) {

    /** Aplica la divisa por defecto y valida el número de destino, el importe y la divisa. */
    public TransferCommand {
        Objects.requireNonNull(sourceAccountId, "sourceAccountId");
        Objects.requireNonNull(targetAccountNumber, "targetAccountNumber");
        Objects.requireNonNull(amount, "amount");
        currency = Objects.requireNonNullElse(currency, CommandValidation.DEFAULT_CURRENCY);
        if (!targetAccountNumber.replace(" ", "").toUpperCase().matches("ES\\d{22}")) {
            throw new InvalidValueException("error.target-account-number.invalid",
                    "El número de cuenta de destino debe ser ES seguido de 22 dígitos: {0}", targetAccountNumber);
        }
        CommandValidation.requireValidMovement(amount, currency);
    }

    /**
     * La orden en euros.
     *
     * @param sourceAccountId     cuenta de origen
     * @param targetAccountNumber número de la cuenta de destino
     * @param amount              importe a transferir, en euros
     * @return la orden de transferencia en euros
     */
    public static TransferCommand of(UUID sourceAccountId, String targetAccountNumber, BigDecimal amount) {
        return new TransferCommand(sourceAccountId, targetAccountNumber, amount, null);
    }
}
