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

    public static Customer register(String fullName, TaxId taxId, EmailAddress email) {
        return create(UUID.randomUUID(), fullName, taxId, email);
    }

    /**
     * Reconstruye un cliente ya guardado, con su identidad (#150). Solo lo usan los adaptadores de persistencia; los
     * datos cumplen las mismas reglas que en el alta.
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

    public UUID id() {
        return id;
    }

    public TaxId taxId() {
        return taxId;
    }

    public String fullName() {
        return fullName;
    }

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
