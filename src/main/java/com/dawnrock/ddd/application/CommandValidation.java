package com.dawnrock.ddd.application;

import java.math.BigDecimal;
import java.util.Currency;

import com.dawnrock.ddd.domain.model.InvalidValueException;

/** Comprobaciones de formato que comparten los commands antes de llegar al dominio. */
final class CommandValidation {

    /**
     * Importe máximo de una operación (ingreso, retirada, transferencia o depósito inicial). Es un límite técnico de
     * la entrada, no una regla de negocio: evita importes absurdos como {@code 1e308} (#108).
     */
    static final BigDecimal MAX_AMOUNT = new BigDecimal("999999999.99");

    /** Divisa de un command que no la indica (#219: el valor por defecto que antes daba Immutables). */
    static final String DEFAULT_CURRENCY = "EUR";

    /**
     * Valor sin escala del umbral de redondeo a cero: 5, que a escala {@code digits + 1} vale {@code 0,5 · 10^-digits}
     * (la mitad de la unidad menor de la divisa). Un importe positivo por debajo se redondea a cero con HALF_UP (#307).
     */
    private static final long ROUND_TO_ZERO_HALF = 5L;

    private static final AmountRules MOVEMENT = new AmountRules("El importe", "validation.amount.positive",
            "validation.amount.max");
    private static final AmountRules INITIAL_DEPOSIT = new AmountRules("El depósito inicial",
            "validation.initial-deposit.positive", "validation.initial-deposit.max");

    private CommandValidation() {
    }

    /** {@code true} si {@code code} es un código ISO 4217 en mayúsculas y existente. */
    static boolean isIsoCurrency(String code) {
        try {
            return code.equals(Currency.getInstance(code).getCurrencyCode());
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    /**
     * Exige que {@code value} cumpla {@code pattern}; si no, lo rechaza con el código {@code code} (sin datos: las claves
     * {@code validation.*} las comparte la anotación de Bean Validation) y su texto en español.
     */
    static void requireMatching(String value, String pattern, String code, String spanishText) {
        if (!value.matches(pattern)) {
            throw new InvalidValueException(code, spanishText);
        }
    }

    /**
     * Como {@link #requireMatching}, para un campo opcional: vacío (su valor por defecto, no indicado) se acepta sin
     * mirar el patrón; en blanco sí se comprueba.
     */
    static void requireMatchingIfPresent(String value, String pattern, String code, String spanishText) {
        if (!value.isEmpty()) {
            requireMatching(value, pattern, code, spanishText);
        }
    }

    /** Como {@link #requireMatchingIfPresent}, pero un valor en blanco también cuenta como no indicado. */
    static void requireMatchingUnlessBlank(String value, String pattern, String code, String spanishText) {
        if (!value.isBlank()) {
            requireMatching(value, pattern, code, spanishText);
        }
    }

    /** Exige que {@code value} no esté vacío ni en blanco; si lo está, lo rechaza con {@code code}. */
    static void requireNotBlank(String value, String code, String spanishText) {
        if (value.isBlank()) {
            throw new InvalidValueException(code, spanishText);
        }
    }

    /**
     * Exige que {@code code} sea un código ISO 4217 válido. Es el único sitio con el mensaje de divisa no válida.
     */
    static void requireIsoCurrency(String code) {
        if (!isIsoCurrency(code)) {
            throw new InvalidValueException("error.currency.invalid", "La divisa {0} no es un código ISO 4217 válido",
                    code);
        }
    }

    /**
     * Exige una divisa ISO 4217 válida y un importe positivo después de redondearlo (HALF_UP) a los decimales de esa
     * divisa, igual que hace {@code MonetaryAmount}, y no mayor que {@link #MAX_AMOUNT} tal como llega (sin redondear,
     * igual que el {@code @DecimalMax} de la API y el {@code maximum} del contrato).
     */
    static void requireValidMovement(BigDecimal amount, String currency) {
        requireIsoCurrency(currency);
        requireValidAmount(amount, currency, MOVEMENT);
    }

    /**
     * Mismas reglas de importe para el depósito inicial de una apertura. La divisa ya debe ser un código ISO 4217
     * válido: cada command la comprueba antes con {@link #requireIsoCurrency}.
     */
    static void requireValidInitialDeposit(BigDecimal amount, String currency) {
        requireValidAmount(amount, currency, INITIAL_DEPOSIT);
    }

    /**
     * Exige un motivo (de un asiento manual o de una anulación, #260) que no esté en blanco y tenga como mucho
     * {@code maxLength} caracteres; si no, lo rechaza con {@code validation.journal-entry.reason}.
     */
    static void requireReason(String reason, int maxLength) {
        if (reason.isBlank() || reason.length() > maxLength) {
            throw new InvalidValueException("validation.journal-entry.reason",
                    "El motivo no puede estar en blanco ni pasar de %d caracteres".formatted(maxLength));
        }
    }

    /**
     * Exige un importe en divisa (#260) positivo después de redondearlo (HALF_UP) a los decimales de {@code currency}, que
     * ya debe ser un código ISO 4217 válido, y no mayor que {@link #MAX_AMOUNT} tal como llega.
     */
    static void requireValidForeignAmount(BigDecimal amount, String currency) {
        int digits = Currency.getInstance(currency).getDefaultFractionDigits();
        if (amount.signum() <= 0 || amount.compareTo(roundsToZeroThreshold(digits)) < 0
                || amount.compareTo(MAX_AMOUNT) > 0) {
            throw new InvalidValueException("validation.journal-entry.foreign-amount",
                    "El importe en divisa debe ser positivo y no pasar de " + MAX_AMOUNT.toPlainString());
        }
    }

    private static void requireValidAmount(BigDecimal amount, String currency, AmountRules rules) {
        int digits = Currency.getInstance(currency).getDefaultFractionDigits();
        // Se comprueba la magnitud con compareTo, que no expande el valor a un entero gigante, ANTES de redondear: así
        // un importe con un exponente enorme (p. ej. 1E50000000) se rechaza enseguida en vez de obligar a construir un
        // BigInteger de millones de cifras (#307). Un importe positivo que se redondea a cero (0.001 EUR) se rechaza
        // como no positivo, igual que cuando se redondeaba con setScale.
        if (amount.signum() <= 0 || amount.compareTo(roundsToZeroThreshold(digits)) < 0) {
            throw new InvalidValueException(rules.positiveCode(), rules.subject() + " debe ser positivo");
        }
        if (amount.compareTo(MAX_AMOUNT) > 0) {
            throw new InvalidValueException(rules.maxCode(),
                    rules.subject() + " no puede superar " + MAX_AMOUNT.toPlainString());
        }
    }

    /**
     * Importe mínimo que, redondeado (HALF_UP) a {@code digits} decimales, no da cero: {@code 0,5 · 10^-digits} (0,005
     * para los 2 decimales del euro). Por debajo, el importe se redondea a cero y se trata como no positivo.
     */
    private static BigDecimal roundsToZeroThreshold(int digits) {
        return BigDecimal.valueOf(ROUND_TO_ZERO_HALF, digits + 1);
    }

    /**
     * Los códigos de las reglas de un importe y el sujeto de su texto en español. Un código por sujeto: el texto no se
     * compone con trozos de frase, que no se traducen (ADR 0029).
     */
    private record AmountRules(String subject, String positiveCode, String maxCode) {
    }
}
