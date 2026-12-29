package com.dawnrock.ddd.adapter.in.web;

import java.math.BigDecimal;
import java.time.Instant;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import com.dawnrock.ddd.application.OpenAccountCommand;
import com.dawnrock.ddd.application.SignUpCommand;
import com.dawnrock.ddd.adapter.in.CustomerRegistration;
import com.dawnrock.ddd.adapter.in.Usernames;

import org.springframework.validation.BindingResult;

import lombok.Getter;
import lombok.Setter;

/**
 * Formulario del alta de cliente en tres pasos. Vive en la sesión del servidor ({@code @SessionAttributes}) mientras
 * dura el alta; cada paso valida solo su grupo. Misma validación que {@code SignUpRequest} (REST), según "Shared
 * input-adapter validation" de {@code docs/contracts/customer-sign-up.md}.
 *
 * <p>Los avances de paso no tienen setter: el navegador no puede marcarlos enviando un parámetro.
 */
@Getter
@Setter
public class SignUpForm {

    /** Paso 1: datos personales. */
    public interface PersonalData {
    }

    /** Paso 2 en modo clásico: el usuario (la contraseña va aparte, en {@link LocalPassword}). */
    public interface Access {
    }

    /** Paso 2 en modo Auth0 (#198): solo el usuario; el cliente entrará con su cuenta de Auth0, sin contraseña local. */
    public interface ExternalAccess {
    }

    /** Contraseña local del paso 2: el controlador la valida a mano, solo en modo clásico. */
    public interface LocalPassword {
    }

    /** Paso 3: depósito inicial y aceptación de las condiciones. */
    public interface AccountData {
    }

    @NotBlank(groups = PersonalData.class, message = "{validation.full-name.required}")
    private String fullName;

    @NotBlank(groups = PersonalData.class, message = "{validation.tax-id.required}")
    @Pattern(groups = PersonalData.class, regexp = OpenAccountCommand.TAX_ID_PATTERN,
            message = "{" + OpenAccountCommand.TAX_ID_CODE + "}")
    private String taxId;

    @NotBlank(groups = PersonalData.class, message = "{validation.email.required}")
    @Pattern(groups = PersonalData.class, regexp = SignUpCommand.EMAIL_PATTERN,
            message = "{validation.email.format}")
    private String email;

    /** Usuario con el que entrará; mismo formato que el command. */
    @NotBlank(groups = {Access.class, ExternalAccess.class}, message = "{validation.username.required}")
    @Pattern(groups = {Access.class, ExternalAccess.class}, regexp = OpenAccountCommand.USERNAME_PATTERN,
            message = "{" + OpenAccountCommand.USERNAME_CODE + "}")
    private String username;

    /** Solo vive en la sesión del servidor entre los pasos 2 y 3; ninguna plantilla la pinta. */
    @NotBlank(groups = LocalPassword.class, message = "{validation.password.required}")
    @Size(groups = LocalPassword.class, min = CustomerRegistration.MINIMUM_PASSWORD_LENGTH,
            message = "{validation.password.min-length}")
    private String password;

    private String passwordRepetition;

    @NotNull(groups = AccountData.class, message = "{validation.initial-deposit.required}")
    @DecimalMin(groups = AccountData.class, value = "0.005", message = "{validation.initial-deposit.positive}")
    @DecimalMax(groups = AccountData.class, value = "999999999.99", message = "{validation.initial-deposit.max}")
    private BigDecimal initialDeposit;

    @Pattern(groups = AccountData.class, regexp = "[A-Z]{3}",
            message = "{validation.currency.format}")
    private String currency = "EUR";

    @AssertTrue(groups = AccountData.class, message = "{validation.terms.accepted}")
    private boolean conditionsAccepted;

    /** Alta con una identidad de Auth0, sin contraseña local (#198). Sin setter: solo {@link #startExternalIdentity}. */
    @Setter(lombok.AccessLevel.NONE)
    private boolean externalIdentity;

    /** El {@code sub} de Auth0 con el que empezó el alta en modo Auth0: solo esa identidad puede continuarla. */
    @Setter(lombok.AccessLevel.NONE)
    private String externalSubject;

    /** Cuándo empezó el alta en modo Auth0: no puede durar más que {@code SignUpController.AUTH0_WIZARD_LIMIT}. */
    @Setter(lombok.AccessLevel.NONE)
    private Instant externalStartedAt;

    @Setter(lombok.AccessLevel.NONE)
    private boolean personalDataDone;

    @Setter(lombok.AccessLevel.NONE)
    private boolean accessDone;

    /**
     * Pone el formulario en modo Auth0 para la identidad {@code subject}, con el correo que da Auth0 (editable y solo
     * informativo; vacío si no hay). El navegador no puede activar el modo ni cambiar la identidad: no hay setters.
     */
    /**
     * Pone el formulario en modo Auth0 para la identidad {@code subject}, con el correo que da Auth0 (editable y solo
     * informativo; vacío si no hay). El navegador no puede activar el modo ni cambiar la identidad: no hay setters.
     *
     * @param subject   identificador ({@code sub}) de la identidad de Auth0
     * @param email     correo que da Auth0, o {@code null}
     * @param startedAt instante en que empieza el alta en modo Auth0
     */
    public void startExternalIdentity(String subject, String email, Instant startedAt) {
        externalIdentity = true;
        externalSubject = subject;
        externalStartedAt = startedAt;
        this.email = email == null ? "" : email;
    }

    /**
     * Si el paso 1 tiene errores que el cliente pueda arreglar. En modo Auth0 el correo es el verificado de Auth0, de
     * solo lectura (#233): sus errores (un valor manipulado por el navegador) no cuentan.
     */
    /**
     * Si el paso 1 tiene errores que el cliente pueda arreglar. En modo Auth0 el correo es el verificado de Auth0, de
     * solo lectura (#233): sus errores (un valor manipulado por el navegador) no cuentan.
     *
     * @param result resultado de la validación del paso 1
     * @return {@code true} si hay errores que el cliente puede corregir
     */
    public boolean hasErrorsToFix(BindingResult result) {
        if (!externalIdentity) {
            return result.hasErrors();
        }
        return result.getGlobalErrorCount() + result.getFieldErrorCount() - result.getFieldErrorCount("email") > 0;
    }

    /** Marca el paso 1 como completado, para poder pasar al paso 2. */
    public void completePersonalData() {
        personalDataDone = true;
    }

    /** Marca el paso 2 como completado, para poder pasar al paso 3. */
    public void completeAccess() {
        accessDone = true;
    }

    /** Borra la contraseña de la sesión (tras un error o al terminar). */
    public void clearPassword() {
        password = null;
        passwordRepetition = null;
    }

    /** El paso 2 con errores deja de dar por hecho el acceso (y no conserva la contraseña). */
    public void resetAccess() {
        accessDone = false;
        clearPassword();
    }

    /** Un paso con errores deja de dar por hecho lo que viene detrás. */
    public void resetProgress() {
        personalDataDone = false;
        accessDone = false;
    }

    /**
     * El usuario se guarda en minúsculas y sin espacios alrededor (#152): «Margaret» se da de alta como «margaret». Solo
     * en la web; la API exige el formato exacto. Lombok no genera este setter porque ya existe.
     *
     * @param username usuario tal como lo escribe el cliente
     */
    public void setUsername(String username) {
        this.username = Usernames.normalize(username);
    }
}
