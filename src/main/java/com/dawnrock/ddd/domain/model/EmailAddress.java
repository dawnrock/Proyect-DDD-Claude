package com.dawnrock.ddd.domain.model;

import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Correo electrónico de un cliente: algo, una arroba y un dominio con al menos un punto, sin espacios. Se normaliza
 * (sin espacios alrededor, en minúsculas) (R29).
 *
 * @param value correo electrónico tal como lo escribe el cliente
 */
public record EmailAddress(String value) {

    private static final Pattern FORMAT = Pattern.compile("[^@\\s]+@[^@\\s]+\\.[^@\\s]+");

    /** Comprueba que el correo no es nulo y tiene formato válido, y lo normaliza (R29). */
    public EmailAddress {
        Objects.requireNonNull(value, "El correo electrónico es obligatorio");
        value = value.trim().toLowerCase(Locale.ROOT);
        if (!FORMAT.matcher(value).matches()) {
            throw new InvalidValueException("validation.email.format", "El correo electrónico no es válido");
        }
    }

    @Override
    public String toString() {
        return value;
    }
}
