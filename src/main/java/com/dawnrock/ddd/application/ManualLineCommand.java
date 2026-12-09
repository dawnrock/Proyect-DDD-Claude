package com.dawnrock.ddd.application;

import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import com.dawnrock.ddd.domain.model.InvalidValueException;

/**
 * Una línea de un asiento manual (#260). Valida su formato al construirse, antes de llegar al dominio: cuenta y lado
 * conocidos, importe en euros positivo y, si lleva importe en divisa, positivo y con una divisa ISO 4217. Que la línea
 * cuadre con las demás, que no toque los depósitos de clientes y que el importe en divisa vaya solo en la posición en
 * divisa lo decide el dominio (R43).
 *
 * @param account         cuenta contable: una de {@link #ACCOUNTS}
 * @param side            {@code DEBIT} o {@code CREDIT}
 * @param amount          importe en la divisa del libro (EUR)
 * @param foreignAmount   importe en divisa; solo en una línea de la posición en divisa
 * @param foreignCurrency divisa del importe en divisa (ISO 4217); presente si y solo si lo está {@code foreignAmount}
 */
public record ManualLineCommand(String account, String side, BigDecimal amount, Optional<BigDecimal> foreignAmount,
                                Optional<String> foreignCurrency) {

    /**
     * Las cuentas contables que puede llevar un asiento manual: todas menos los depósitos de clientes, que solo mueven
     * las cuentas corrientes (R42, R43). En el orden en que las muestra la web.
     */
    public static final List<String> ACCOUNTS = List.of("CASH", "FOREIGN_CURRENCY_POSITION", "FX_INCOME",
            "OPERATING_EXPENSES", "BANK_EQUITY");

    /** Los lados de una línea. */
    public static final List<String> SIDES = List.of("DEBIT", "CREDIT");

    /**
     * Valida el formato de la línea: cuenta y lado conocidos, importe en euros positivo y, si lleva importe en divisa,
     * que vayan juntos y con una divisa ISO 4217.
     */
    public ManualLineCommand {
        Objects.requireNonNull(account, "account");
        Objects.requireNonNull(side, "side");
        Objects.requireNonNull(amount, "amount");
        Objects.requireNonNull(foreignAmount, "foreignAmount");
        Objects.requireNonNull(foreignCurrency, "foreignCurrency");
        if (!ACCOUNTS.contains(account)) {
            throw new InvalidValueException("validation.journal-entry.account",
                    "La cuenta contable no existe o no admite asientos manuales");
        }
        if (!SIDES.contains(side)) {
            throw new InvalidValueException("validation.journal-entry.side", "El lado debe ser el debe o el haber");
        }
        CommandValidation.requireValidMovement(amount, CommandValidation.DEFAULT_CURRENCY);
        if (foreignAmount.isPresent() != foreignCurrency.isPresent()) {
            throw new InvalidValueException("validation.journal-entry.foreign-amount",
                    "El importe en divisa y su divisa van juntos");
        }
        foreignCurrency.ifPresent(CommandValidation::requireIsoCurrency);
        foreignAmount.ifPresent(foreign -> CommandValidation.requireValidForeignAmount(foreign, foreignCurrency.get()));
    }

    /**
     * Una línea en euros, sin importe en divisa.
     *
     * @param account cuenta contable de la línea
     * @param side    lado de la línea: {@code DEBIT} o {@code CREDIT}
     * @param amount  importe en euros
     * @return la línea, sin importe en divisa
     */
    public static ManualLineCommand of(String account, String side, BigDecimal amount) {
        return new ManualLineCommand(account, side, amount, Optional.empty(), Optional.empty());
    }
}
