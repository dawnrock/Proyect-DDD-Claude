package com.dawnrock.ddd.domain.model;

import java.util.Objects;
import java.util.UUID;

/**
 * Cliente de monA Bank: la persona que se identifica por su documento y puede tener varias cuentas. No conoce a los
 * usuarios (el dominio no conoce a nadie): la relación cliente-usuario vive en el puerto de salida
 * {@code CustomerOwnershipRepository}, de {@code application}. Que dos clientes no compartan documento (R30) lo
 * garantiza el repositorio y lo comprueban los casos de uso.
 */
public class Customer {

    private final UUID id;
    private final TaxId taxId;
    private final String fullName;
    private final EmailAddress email;

    private Customer(UUID id, String fullName, TaxId taxId, EmailAddress email) {
        this.id = id;
        this.fullName = fullName;
        this.taxId = taxId;
        this.email = email;
    }

    /**
     * Registra un cliente nuevo, con un id generado para él.
     *
     * @param fullName nombre completo del cliente
     * @param taxId    documento del cliente
     * @param email    correo del cliente
     * @return el cliente registrado
     */
    public static Customer register(String fullName, TaxId taxId, EmailAddress email) {
        return create(UUID.randomUUID(), fullName, taxId, email);
    }

    /**
     * Reconstruye un cliente ya guardado, con su identidad (#150). Solo lo usan los adaptadores de persistencia; los
     * datos cumplen las mismas reglas que en el alta.
     *
     * @param id       identificador del cliente guardado
     * @param fullName nombre completo guardado
     * @param taxId    documento guardado
     * @param email    correo guardado
     * @return el cliente reconstruido
     */
    public static Customer reconstitute(UUID id, String fullName, TaxId taxId, EmailAddress email) {
        return create(Objects.requireNonNull(id, "El id del cliente es obligatorio"), fullName, taxId, email);
    }

    private static Customer create(UUID id, String fullName, TaxId taxId, EmailAddress email) {
        Objects.requireNonNull(fullName, "El nombre del cliente es obligatorio");
        if (fullName.isBlank()) {
            throw new InvalidValueException("error.customer.name-blank", "El nombre del cliente no puede estar vacío");
        }
        return new Customer(id, fullName.strip(),
                Objects.requireNonNull(taxId, "El documento del cliente es obligatorio"),
                Objects.requireNonNull(email, "El correo del cliente es obligatorio"));
    }

    /**
     * Identidad del cliente: dos clientes son el mismo si tienen el mismo id.
     *
     * @return el identificador del cliente
     */
    public UUID id() {
        return id;
    }

    /**
     * Documento (NIF) del cliente; identifica al cliente frente al banco (R30).
     *
     * @return el documento del cliente
     */
    public TaxId taxId() {
        return taxId;
    }

    /**
     * Nombre completo del cliente, sin espacios al principio ni al final.
     *
     * @return el nombre completo
     */
    public String fullName() {
        return fullName;
    }

    /**
     * Correo electrónico del cliente, normalizado (R29).
     *
     * @return el correo del cliente
     */
    public EmailAddress email() {
        return email;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof Customer that)) {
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
        return "%s [%s]".formatted(fullName, taxId);
    }
}
