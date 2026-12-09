package com.dawnrock.ddd.domain.model;

/** R43: un asiento manual que el libro mayor no admite (#260). Un código por regla. */
public final class InvalidJournalEntryException extends DomainException {

    private InvalidJournalEntryException(String code, String spanishText) {
        super(code, spanishText);
    }

    /**
     * El debe y el haber no suman lo mismo (R38).
     *
     * @return la excepción que indica que el asiento no cuadra
     */
    public static InvalidJournalEntryException unbalanced() {
        return new InvalidJournalEntryException("error.journal-entry.unbalanced",
                "El asiento no cuadra: el debe y el haber deben sumar lo mismo");
    }

    /**
     * Menos de dos líneas (R38).
     *
     * @return la excepción que indica que el asiento tiene menos de dos líneas
     */
    public static InvalidJournalEntryException lines() {
        return new InvalidJournalEntryException("error.journal-entry.lines",
                "Un asiento necesita al menos dos líneas");
    }

    /**
     * Una línea en los depósitos de clientes, que solo mueven las cuentas corrientes (R42, R43).
     *
     * @return la excepción que indica que el asiento toca los depósitos de clientes
     */
    public static InvalidJournalEntryException customerDeposits() {
        return new InvalidJournalEntryException("error.journal-entry.customer-deposits",
                "Un asiento manual no puede tocar los depósitos de clientes");
    }

    /**
     * Sin motivo, o con uno de más de 500 caracteres (R43, R44).
     *
     * @return la excepción que indica que el motivo falta o es demasiado largo
     */
    public static InvalidJournalEntryException reason() {
        return new InvalidJournalEntryException("error.journal-entry.reason",
                "El asiento necesita un motivo de 500 caracteres como mucho");
    }

    /**
     * Una línea de la posición en divisa sin su importe en divisa, o uno en otra cuenta o en euros (R43).
     *
     * @return la excepción que indica que el importe en divisa no es válido
     */
    public static InvalidJournalEntryException foreignAmount() {
        return new InvalidJournalEntryException("error.journal-entry.foreign-amount",
                "Solo una línea de la posición en divisa lleva importe en divisa, y siempre en una divisa distinta "
                        + "del euro");
    }
}
