package com.dawnrock.ddd.domain.model;

import java.util.Objects;
import java.util.UUID;

/**
 * Titular de una cuenta corriente: la persona a la que pertenece la cuenta. Tiene identidad propia (su id), nombre
 * completo, NIF y segmento.
 */
public class AccountHolder {

    private final UUID id;
    private final TaxId taxId;
    private String fullName;
    private CustomerSegment segment;

    private AccountHolder(UUID id, String fullName, TaxId taxId, CustomerSegment segment) {
        this.id = id;
        this.fullName = fullName;
        this.taxId = taxId;
        this.segment = segment;
    }

    /**
     * Da de alta a un titular. Conserva su NIF porque sus ingresos se vuelven a verificar con él cuando toca revisar
     * su segmento.
     *
     * @param fullName nombre completo del titular; no puede estar vacío
     * @param taxId    NIF del titular
     * @param segment  segmento inicial del titular
     * @return el titular dado de alta, con un id nuevo
     */
    public static AccountHolder register(String fullName, TaxId taxId, CustomerSegment segment) {
        return new AccountHolder(UUID.randomUUID(), requireName(fullName),
                Objects.requireNonNull(taxId, "El NIF del titular es obligatorio"),
                Objects.requireNonNull(segment, "El segmento del titular es obligatorio"));
    }

    /**
     * Reconstruye un titular ya guardado, con su identidad y su segmento (#150). Solo lo usan los adaptadores de
     * persistencia al reconstituir la cuenta.
     *
     * @param id       identificador del titular ya guardado
     * @param fullName nombre completo del titular; no puede estar vacío
     * @param taxId    NIF del titular
     * @param segment  segmento guardado del titular
     * @return el titular reconstruido, con el mismo id
     */
    public static AccountHolder reconstitute(UUID id, String fullName, TaxId taxId, CustomerSegment segment) {
        return new AccountHolder(Objects.requireNonNull(id, "El id del titular es obligatorio"), requireName(fullName),
                Objects.requireNonNull(taxId, "El NIF del titular es obligatorio"),
                Objects.requireNonNull(segment, "El segmento del titular es obligatorio"));
    }

    /**
     * Cambia el nombre completo del titular. El nombre nuevo no puede estar vacío.
     *
     * @param fullName nombre completo nuevo del titular
     */
    public void rename(String fullName) {
        this.fullName = requireName(fullName);
    }

    /** Solo la cuenta decide el segmento (por saldo o tras una revisión): de ahí la visibilidad de paquete. */
    void promoteToHighNetWorth() {
        this.segment = CustomerSegment.HIGH_NET_WORTH;
    }

    void demoteToRetail() {
        this.segment = CustomerSegment.RETAIL;
    }

    /**
     * Indica si el titular tiene el segmento de alto patrimonio.
     *
     * @return {@code true} si el segmento es de alto patrimonio
     */
    public boolean isHighNetWorth() {
        return segment == CustomerSegment.HIGH_NET_WORTH;
    }

    /**
     * Identificador del titular, asignado al darlo de alta.
     *
     * @return el id del titular
     */
    public UUID id() {
        return id;
    }

    /**
     * NIF del titular.
     *
     * @return el NIF del titular
     */
    public TaxId taxId() {
        return taxId;
    }

    /**
     * Nombre completo del titular.
     *
     * @return el nombre completo del titular
     */
    public String fullName() {
        return fullName;
    }

    /**
     * Segmento actual del titular: minorista o alto patrimonio.
     *
     * @return el segmento actual del titular
     */
    public CustomerSegment segment() {
        return segment;
    }

    private static String requireName(String fullName) {
        Objects.requireNonNull(fullName, "El nombre del titular es obligatorio");
        if (fullName.isBlank()) {
            throw new InvalidValueException("error.holder.name-blank", "El nombre del titular no puede estar vacío");
        }
        return fullName;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof AccountHolder that)) {
            return false;
        }
        return id.equals(that.id);
    }

    @Override
    public int hashCode() {
        return id.hashCode();
    }

    @Override
    public String toString() {
        return "%s [%s]".formatted(fullName, segment);
    }
}
