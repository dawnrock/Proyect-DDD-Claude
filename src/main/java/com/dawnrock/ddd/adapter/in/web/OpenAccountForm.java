package com.dawnrock.ddd.adapter.in.web;

import java.math.BigDecimal;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import com.dawnrock.ddd.application.OpenAccountCommand;
import com.dawnrock.ddd.application.SignUpCommand;
import com.dawnrock.ddd.adapter.in.Usernames;

import lombok.Getter;
import lombok.Setter;

/**
 * Formulario de alta de cuenta del administrador. Aplica la misma validación que {@code OpenAccountRequest} (REST).
 * Sin IBAN: lo asigna el banco. Para un cliente nuevo hacen falta nombre, correo y usuario; para uno existente basta
 * su documento. Contrato: {@code docs/contracts/customer-sign-up.md}.
 */
@Getter
@Setter
public class OpenAccountForm {

    @NotBlank(message = "{validation.holder-tax-id.required}")
    @Pattern(regexp = OpenAccountCommand.TAX_ID_PATTERN, message = "{" + OpenAccountCommand.TAX_ID_CODE + "}")
    private String holderTaxId;

    /** Obligatorio solo para un cliente nuevo; para uno existente, en blanco o igual al suyo. */
    private String holderName;

    /** Obligatorio solo para un cliente nuevo. */
    @Pattern(regexp = "^$|" + SignUpCommand.EMAIL_PATTERN, message = "{validation.email.format}")
    private String holderEmail;

    /** Usuario (cliente) que verá y operará la cuenta; obligatorio solo para un cliente nuevo. */
    @Pattern(regexp = "^$|" + OpenAccountCommand.USERNAME_PATTERN,
            message = "{" + OpenAccountCommand.OWNER_USERNAME_CODE + "}")
    private String ownerUsername;

    @NotNull(message = "{validation.initial-deposit.required}")
    @DecimalMin(value = "0.005", message = "{validation.initial-deposit.positive}")
    @DecimalMax(value = "999999999.99", message = "{validation.initial-deposit.max}")
    private BigDecimal initialDeposit;

    @Pattern(regexp = "[A-Z]{3}", message = "{validation.currency.format}")
    private String currency = "EUR";

    /**
     * Como en el alta (#152): el usuario del titular se envía en minúsculas y sin espacios alrededor.
     *
     * @param ownerUsername usuario que verá y operará la cuenta, tal como lo escribe el administrador
     */
    public void setOwnerUsername(String ownerUsername) {
        this.ownerUsername = Usernames.normalize(ownerUsername);
    }
}
