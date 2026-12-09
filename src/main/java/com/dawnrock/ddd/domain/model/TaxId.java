package com.dawnrock.ddd.domain.model;

import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Documento de identidad español: DNI (8 dígitos y una letra) o NIE ({@code X}, {@code Y} o {@code Z}, 7 dígitos y una
 * letra). Se normaliza (sin espacios, en mayúsculas) y se comprueba la letra de control (R27). Identifica al titular
 * ante la agencia tributaria que verifica sus ingresos.
 *
 * @param value el DNI o el NIE tal como se escribió; se guarda normalizado
 */
public record TaxId(String value) {

    private static final Pattern DOCUMENT = Pattern.compile("[XYZ0-9]\\d{7}[A-Z]");
    private static final String CONTROL_LETTERS = "TRWAGMYFPDXBNJZSQVHLCKE";
    /** Posición de la letra de control, tras los 8 caracteres numéricos (o la letra del NIE y 7 dígitos). */
    private static final int CONTROL_LETTER_POSITION = 8;

    /** Normaliza el documento y comprueba su formato y su letra de control. */
    public TaxId {
        Objects.requireNonNull(value, "El NIF es obligatorio");
        value = value.replace(" ", "").toUpperCase(Locale.ROOT);
        if (!DOCUMENT.matcher(value).matches()) {
            throw new InvalidValueException("validation.tax-id.format", "El documento debe ser un DNI o un NIE");
        }
        if (value.charAt(CONTROL_LETTER_POSITION) != controlLetter(value)) {
            throw new InvalidValueException("error.tax-id.control-letter",
                    "La letra de control del documento {0} no es correcta", value);
        }
    }

    private static char controlLetter(String document) {
        char first = document.charAt(0);
        String digits = switch (first) {
            case 'X' -> "0";
            case 'Y' -> "1";
            case 'Z' -> "2";
            default -> String.valueOf(first);
        } + document.substring(1, CONTROL_LETTER_POSITION);
        return CONTROL_LETTERS.charAt(Integer.parseInt(digits) % CONTROL_LETTERS.length());
    }

    @Override
    public String toString() {
        return value;
    }
}
