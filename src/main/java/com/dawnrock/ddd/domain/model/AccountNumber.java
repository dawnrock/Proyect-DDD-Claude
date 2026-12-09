package com.dawnrock.ddd.domain.model;

import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Número de cuenta: el IBAN español que identifica una cuenta corriente. Es un objeto de valor y siempre lo asigna el
 * banco.
 *
 * @param value IBAN español de 24 caracteres (ES y 22 dígitos); se normaliza sin espacios y en mayúsculas
 */
public record AccountNumber(String value) {

    private static final Pattern SPANISH_IBAN = Pattern.compile("ES\\d{22}");

    /** Entidad (9999, inventada) y oficina (0001) de monA Bank, tras {@code ES} y los dígitos de control. */
    private static final String MON_A_BANK_PREFIX = "99990001";

    /** Posición donde empieza el BBAN (entidad, oficina, control y cuenta): tras {@code ES} y los dos dígitos de control. */
    private static final int BBAN_OFFSET = 4;

    /**
     * Valida el IBAN español y lo normaliza sin espacios y en mayúsculas.
     *
     * @throws InvalidValueException si el valor no es un IBAN español válido
     */
    public AccountNumber {
        Objects.requireNonNull(value, "El número de cuenta es obligatorio");
        value = value.replace(" ", "").toUpperCase();
        if (!SPANISH_IBAN.matcher(value).matches()) {
            throw new InvalidValueException("error.account-number.invalid",
                    "El número de cuenta {0} no es un IBAN español válido", value);
        }
    }

    /**
     * Indica si lo ha generado monA Bank: entidad {@code 9999} y oficina {@code 0001} (R31, R32).
     *
     * @return {@code true} si el número es de monA Bank
     */
    public boolean isMonABank() {
        return value.startsWith(MON_A_BANK_PREFIX, BBAN_OFFSET);
    }

    @Override
    public String toString() {
        return value;
    }
}
