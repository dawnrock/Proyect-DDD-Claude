package com.dawnrock.ddd.adapter.in;

import java.security.SecureRandom;
import java.time.Clock;
import java.util.Base64;
import java.util.Objects;
import java.util.function.Supplier;

import org.springframework.security.core.userdetails.User;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.provisioning.UserDetailsManager;
import org.springframework.stereotype.Component;

import com.dawnrock.ddd.application.AccountSummary;
import com.dawnrock.ddd.application.AccountOpeningCommands;
import com.dawnrock.ddd.application.CheckingAccountQueries;
import com.dawnrock.ddd.application.SignUpCommand;
import com.dawnrock.ddd.application.UnitOfWork;
import com.dawnrock.ddd.domain.model.DuplicateCustomerException;
import com.dawnrock.ddd.domain.model.InvalidValueException;

import lombok.RequiredArgsConstructor;

/**
 * Alta de un cliente con su usuario, compartida por los adaptadores web y REST. La aplicación no conoce Spring
 * Security, así que las credenciales se quedan en los adaptadores de entrada: comprueba que el usuario está libre (en
 * los usuarios y con {@code CheckingAccountQueries.isUsernameTaken}), pide el alta al puerto
 * {@code AccountOpeningCommands.signUp} y crea el usuario con rol {@code USER} y su contraseña cifrada. Todo va en la
 * misma {@link UnitOfWork}: si falla cualquier paso, no queda nada guardado y el alta se puede repetir (#285). Antes de
 * nada reserva un hueco en {@link SignUpLimit} para la IP del cliente (#131, ADR 0018) y lo devuelve si el alta falla:
 * solo cuentan las altas que crean un cliente. Un alta que falla porque el usuario o el documento ya existen cuenta,
 * además, para el límite de sondeo (#139). Contrato: {@code docs/contracts/customer-sign-up.md}.
 */
@Component
@RequiredArgsConstructor
public class CustomerRegistration {

    /** Contraseña mínima del alta. */
    public static final int MINIMUM_PASSWORD_LENGTH = 8;

    /** Motivo de un alta rechazada por el límite, en el evento de seguridad (#232). */
    private static final String LIMIT_REACHED = "limit-reached";

    private static final int UNUSABLE_PASSWORD_BYTES = 32;

    private final AccountOpeningCommands commands;
    private final CheckingAccountQueries queries;
    private final UserDetailsManager users;
    private final PasswordEncoder passwordEncoder;
    private final SignUpLimit signUpLimit;
    private final SecurityEvents events;
    private final ExternalIdentities identities;
    private final Clock clock;
    private final AuthProperties auth;
    private final UnitOfWork unitOfWork;
    private final SecureRandom random = new SecureRandom();

    /**
     * Da de alta al cliente, le abre su primera cuenta y crea su usuario. Los pasos van bajo un mismo cierre, así que
     * dos altas con el mismo usuario no pueden pasar a la vez la comprobación del primero.
     *
     * @param command     datos del alta: nombre, documento, correo, usuario, depósito inicial y divisa
     * @param rawPassword contraseña en claro, que se guarda cifrada en el usuario
     * @param clientIp    IP del cliente, para el límite de altas (la da {@link ClientIpResolver})
     * @return el resumen de la cuenta abierta, con el IBAN asignado
     * @throws TooManySignUpsException si la IP o el total de altas llegó al límite (no se abre nada)
     * @throws UsernameTakenException si el usuario ya existe (no se abre nada)
     * @throws DuplicateCustomerException si ya hay un cliente con ese documento
     * @throws com.dawnrock.ddd.domain.model.InsufficientInitialDepositException si el depósito no llega al mínimo
     * @throws IllegalArgumentException si la contraseña tiene menos de {@value #MINIMUM_PASSWORD_LENGTH} caracteres
     * @throws IllegalStateException sin autenticación local ({@code app.auth.local=false}, #199): en el modo realista
     *                               solo hay alta por Auth0. Los adaptadores ya no lo ofrecen; esto es una segunda barrera
     */
    public synchronized AccountSummary register(SignUpCommand command, String rawPassword, String clientIp) {
        if (!auth.local()) {
            throw new IllegalStateException(
                    "El alta con contraseña no está disponible sin autenticación local: el alta es con Auth0");
        }
        return reserveAndSignUp(command, clientIp, () -> {
            checkPassword(rawPassword);
            return passwordEncoder.encode(rawPassword);
        }, () -> { });
    }

    /**
     * Alta de un cliente con una identidad de Auth0 ya verificada y sin contraseña local (#198, ADR 0024): los mismos
     * pasos y reglas que {@link #register}, pero el usuario se crea con una contraseña inutilizable y queda vinculado a
     * la identidad ({@link ExternalIdentities}). Contrato: {@code docs/contracts/auth0-sign-up.md}.
     *
     * @param command  datos del alta; el correo que se guarda es el que Auth0 ha verificado
     * @param pending  la identidad de Auth0 pendiente de la sesión
     * @param clientIp IP del cliente, para el límite de altas
     * @return el resumen de la cuenta abierta, con el IBAN asignado
     * @throws PendingIdentityExpiredException si la identidad pendiente caducó (no se crea nada)
     * @throws IdentityAlreadyLinkedException si la identidad ya está vinculada a otro usuario, aunque la vincule otra
     *                                        pestaña durante el alta (no se crea nada)
     * @throws TooManySignUpsException si la IP o el total de altas llegó al límite (no se abre nada)
     * @throws UnverifiedEmailException si Auth0 no ha verificado el correo (no se abre ni se reserva nada, #233)
     * @throws UsernameTakenException si el usuario ya existe (no se abre nada)
     * @throws DuplicateCustomerException si ya hay un cliente con ese documento
     * @throws com.dawnrock.ddd.domain.model.InsufficientInitialDepositException si el depósito no llega al mínimo
     */
    public synchronized AccountSummary registerWithExternalIdentity(SignUpCommand command, PendingIdentity pending,
                                                                    String clientIp) {
        Objects.requireNonNull(pending, "Falta la identidad de Auth0 pendiente");
        // Estas comprobaciones no reservan nada ni cuentan para los límites: no revelan ningún documento ni usuario
        if (pending.isExpired(clock)) {
            throw new PendingIdentityExpiredException(pending.provider());
        }
        if (!pending.emailVerified()) {
            throw new UnverifiedEmailException(pending.provider());
        }
        identities.usernameOf(pending.provider(), pending.subject()).ifPresent(linked -> {
            throw new IdentityAlreadyLinkedException(pending.provider(), linked);
        });
        // El correo del cliente es el que Auth0 ha verificado, venga lo que venga en el formulario (#233)
        SignUpCommand withVerifiedEmail = new SignUpCommand(command.fullName(), command.taxId(), pending.email(),
                command.username(), command.initialDeposit(), command.currency());
        return reserveAndSignUp(withVerifiedEmail, clientIp, () -> passwordEncoder.encode(unusablePassword()),
                () -> identities.link(pending.provider(), pending.subject(), withVerifiedEmail.username()));
    }

    /**
     * Reserva un hueco del límite de altas, comprueba el usuario y prepara su contraseña cifrada, y guarda en una sola
     * unidad el cliente con su cuenta, el usuario y lo que añada {@code afterUser}. La contraseña se cifra antes de abrir
     * la unidad: BCrypt es lento a propósito y la unidad retiene el cerrojo de toda la aplicación. Si algo falla, no queda
     * nada guardado: devuelve el hueco y, si el fallo revela que el usuario o el documento existen, cuenta para el sondeo.
     */
    private AccountSummary reserveAndSignUp(SignUpCommand command, String clientIp, Supplier<String> passwordHash,
                                            Runnable afterUser) {
        signUpLimit.tryReserve(clientIp).ifPresent(retryAfter -> {
            recordRejection(events, clientIp);
            throw new TooManySignUpsException(retryAfter);
        });
        try {
            if (users.userExists(command.username()) || queries.isUsernameTaken(command.username())) {
                throw new UsernameTakenException(command.username());
            }
            String hash = passwordHash.get();
            return unitOfWork.execute(() -> {
                AccountSummary account = commands.signUp(command);
                createUser(command.username(), hash);
                afterUser.run();
                return account;
            });
        } catch (RuntimeException e) {
            signUpLimit.release(clientIp);
            if (e instanceof UsernameTakenException || e instanceof DuplicateCustomerException) {
                // Revela que el usuario o el documento existen: cuenta para el límite de sondeo (#139)
                if (signUpLimit.recordFailure(clientIp)) {
                    events.record(SecurityEvent.SIGN_UP_PROBING_LOCKED, clientIp, "too-many-failures");
                }
            }
            throw e;
        }
    }

    /**
     * Registra un alta rechazada por el límite de altas (#232, ADR 0031): la del último paso, aquí, y la del paso 1 de la
     * web, que lo comprueba antes de reservar. Un solo sitio para el evento y su motivo.
     *
     * @param events   registro de eventos de seguridad donde se anota el rechazo
     * @param clientIp IP del cliente cuya alta se rechaza
     */
    public static void recordRejection(SecurityEvents events, String clientIp) {
        events.record(SecurityEvent.SIGN_UP_REJECTED, clientIp, LIMIT_REACHED);
    }

    private static void checkPassword(String rawPassword) {
        if (rawPassword == null || rawPassword.length() < MINIMUM_PASSWORD_LENGTH) {
            throw new InvalidValueException("error.password.too-short", "La contraseña debe tener al menos {0} caracteres",
                    MINIMUM_PASSWORD_LENGTH);
        }
    }

    /** 32 bytes aleatorios que nadie conserva: el usuario creado con ellos no puede entrar con contraseña. */
    private String unusablePassword() {
        byte[] secret = new byte[UNUSABLE_PASSWORD_BYTES];
        random.nextBytes(secret);
        return Base64.getEncoder().encodeToString(secret);
    }

    private void createUser(String username, String passwordHash) {
        try {
            users.createUser(User.withUsername(username).password(passwordHash).roles("USER").build());
        } catch (IllegalArgumentException e) {
            if (users.userExists(username)) {
                throw new UsernameTakenException(username);
            }
            throw e;
        }
    }
}
