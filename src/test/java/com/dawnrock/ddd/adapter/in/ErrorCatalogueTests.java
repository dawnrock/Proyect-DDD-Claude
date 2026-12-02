package com.dawnrock.ddd.adapter.in;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.Reader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Currency;
import java.util.Locale;
import java.util.Properties;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.context.support.ResourceBundleMessageSource;

import com.dawnrock.ddd.application.AccountNotFoundException;
import com.dawnrock.ddd.application.DepositCommand;
import com.dawnrock.ddd.application.ForbiddenOperationException;
import com.dawnrock.ddd.application.NotACustomerException;
import com.dawnrock.ddd.application.OpenAccountCommand;
import com.dawnrock.ddd.application.SignUpCommand;
import com.dawnrock.ddd.application.TargetAccountNotFoundException;
import com.dawnrock.ddd.application.TransferCommand;
import com.dawnrock.ddd.domain.model.AccountHolder;
import com.dawnrock.ddd.domain.model.AccountNumber;
import com.dawnrock.ddd.domain.model.CheckingAccount;
import com.dawnrock.ddd.domain.model.CurrencyMismatchException;
import com.dawnrock.ddd.domain.model.Customer;
import com.dawnrock.ddd.domain.model.CustomerSegment;
import com.dawnrock.ddd.domain.model.DuplicateAccountNumberException;
import com.dawnrock.ddd.domain.model.DuplicateCustomerException;
import com.dawnrock.ddd.domain.model.EmailAddress;
import com.dawnrock.ddd.domain.model.InsufficientInitialDepositException;
import com.dawnrock.ddd.domain.model.InvalidValueException;
import com.dawnrock.ddd.domain.model.MonetaryAmount;
import com.dawnrock.ddd.domain.model.SameAccountTransferException;
import com.dawnrock.ddd.domain.model.TaxId;
import com.dawnrock.ddd.domain.model.TestCheckingAccounts;
import com.dawnrock.ddd.domain.model.Translatable;

/**
 * Catálogo de errores que ve el usuario (#224, ADR 0029): una muestra de cada excepción traducible. Su texto en español
 * ({@code getMessage()}, el de los logs) es exactamente el de {@code messages.properties} con sus datos, y el inglés
 * tiene la clave. Al añadir un error traducible, se añade aquí su muestra.
 */
class ErrorCatalogueTests {

    private static final Locale SPANISH = Locale.of("es");
    private static final Path ENGLISH_BUNDLE = Path.of("src/main/resources/i18n/messages_en.properties");

    /** Igual que la configuración de {@code spring.messages.*} en {@code application.properties}. */
    private static final ResourceBundleMessageSource MESSAGES = new ResourceBundleMessageSource();

    static {
        MESSAGES.setBasename("i18n/messages");
        MESSAGES.setDefaultEncoding(StandardCharsets.UTF_8.name());
        MESSAGES.setFallbackToSystemLocale(false);
    }

    private static final Pattern POSITIONAL = Pattern.compile("\\{\\d+[,}]");

    private static final UUID ID = UUID.fromString("11111111-2222-3333-4444-555555555555");
    private static final BigDecimal TEN = new BigDecimal("10.00");

    static Stream<RuntimeException> samples() {
        AccountNumber account = new AccountNumber("ES9121000418450200051332");
        return Stream.of(
                new CurrencyMismatchException(Currency.getInstance("EUR"), Currency.getInstance("GBP")),
                new DuplicateAccountNumberException(account),
                new DuplicateCustomerException(new TaxId("12345678Z")),
                new InsufficientInitialDepositException(MonetaryAmount.euros("10.00"), MonetaryAmount.euros("50.00")),
                new SameAccountTransferException(account),
                new InvalidValueException("validation.tax-id.format", "El documento debe ser un DNI o un NIE"),
                rejection(() -> new TaxId("12345678A")),
                rejection(() -> new EmailAddress("no-es-un-correo")),
                rejection(() -> new AccountNumber("XX00")),
                rejection(() -> monABankAccount().reassignAccountNumber(account)),
                rejection(() -> monABankAccount().reassignAccountNumber(MONA_BANK)),
                rejection(() -> monABankAccount().deposit(MonetaryAmount.euros("0.00"))),
                rejection(() -> Customer.register(" ", new TaxId("12345678Z"), new EmailAddress("ada@example.com"))),
                rejection(() -> AccountHolder.register(" ", new TaxId("12345678Z"), CustomerSegment.RETAIL)),
                new AccountNotFoundException(ID),
                new TargetAccountNotFoundException(account.toString()),
                ForbiddenOperationException.openAccounts(),
                ForbiddenOperationException.regenerateAccountNumber(),
                new NotACustomerException("ada"),
                rejection(() -> DepositCommand.of(ID, new BigDecimal("0.00"))),
                rejection(() -> DepositCommand.of(ID, new BigDecimal("1000000000.00"))),
                rejection(() -> OpenAccountCommand.forHolder("12345678Z", new BigDecimal("0.00"))),
                rejection(() -> OpenAccountCommand.forHolder("12345678Z", new BigDecimal("1000000000.00"))),
                rejection(() -> new DepositCommand(ID, TEN, "XXZ")),
                rejection(() -> OpenAccountCommand.forHolder("123", TEN)),
                rejection(() -> SignUpCommand.of("Ada", "12345678Z", "no-es-correo", "ada", TEN)),
                rejection(() -> SignUpCommand.of("Ada", "12345678Z", "ada@example.com", "Ada!", TEN)),
                rejection(() -> SignUpCommand.of(" ", "12345678Z", "ada@example.com", "ada", TEN)),
                rejection(() -> OpenAccountCommand.of("Ada", "12345678Z", "ada@example.com", TEN, "Ada!")),
                rejection(() -> TransferCommand.of(ID, "FR76", TEN)),
                new InvalidValueException("error.new-customer.name-required",
                        "El nombre del titular es obligatorio para un cliente nuevo"),
                new InvalidValueException("error.new-customer.email-required",
                        "El correo del titular es obligatorio para un cliente nuevo"),
                new InvalidValueException("error.new-customer.username-required",
                        "El usuario del titular es obligatorio para un cliente nuevo"),
                new InvalidValueException("error.customer.data-mismatch",
                        "El documento {0} ya es de un cliente: deja en blanco nombre, correo y usuario, o indica los suyos",
                        "12345678Z"),
                new InvalidValueException("error.username.taken-by-customer", "El usuario {0} ya es de otro cliente",
                        "ada"),
                new InvalidValueException("error.customer.without-username",
                        "El cliente {0} no tiene usuario asignado: no se le puede abrir otra cuenta", "12345678Z"),
                new UsernameTakenException("ada"),
                new TooManySignUpsException(Duration.ofMinutes(5)),
                new TooManyLoginAttemptsException(Duration.ofMinutes(5)),
                new IdentityAlreadyLinkedException("auth0", "ada"),
                new PendingIdentityExpiredException("auth0"),
                new UnverifiedEmailException("auth0"),
                new InvalidValueException("error.password.too-short", "La contraseña debe tener al menos {0} caracteres",
                        CustomerRegistration.MINIMUM_PASSWORD_LENGTH));
    }

    private static final AccountNumber MONA_BANK = new AccountNumber("ES8099990001450000000001");

    /** Una cuenta de monA Bank, para provocar los rechazos de sus operaciones. */
    private static CheckingAccount monABankAccount() {
        return TestCheckingAccounts.open(MONA_BANK,
                AccountHolder.register("Ada Lovelace", new TaxId("12345678Z"), CustomerSegment.RETAIL),
                MonetaryAmount.euros("100.00"));
    }

    /** La excepción que lanza el dominio al rechazar un valor. */
    private static RuntimeException rejection(Runnable action) {
        try {
            action.run();
        } catch (InvalidValueException e) {
            return e;
        }
        throw new AssertionError("El dominio no rechazó el valor");
    }

    @ParameterizedTest
    @MethodSource("samples")
    @DisplayName("El texto en español del fichero de mensajes, con sus datos, es el de la excepción")
    void theSpanishBundleGivesTheExceptionText(RuntimeException error) {
        Translatable translatable = (Translatable) error;

        String spanish = MESSAGES.getMessage(translatable.messageCode(), translatable.messageArguments().toArray(),
                SPANISH);

        assertThat(spanish).isEqualTo(error.getMessage());
    }

    @ParameterizedTest
    @MethodSource("samples")
    @DisplayName("El fichero en inglés tiene la clave de cada error")
    void theEnglishBundleHasEveryErrorKey(RuntimeException error) throws IOException {
        Properties english = new Properties();
        try (Reader reader = Files.newBufferedReader(ENGLISH_BUNDLE, StandardCharsets.UTF_8)) {
            english.load(reader);
        }

        assertThat(english).containsKey(((Translatable) error).messageCode());
    }

    @ParameterizedTest
    @MethodSource("samples")
    @DisplayName("En cada idioma, el texto de cada error conserva sus apóstrofos (l'import, can't), lleve datos o no (#226)")
    void everyLanguageKeepsTheApostrophesOfEachError(RuntimeException error) {
        Translatable translatable = (Translatable) error;
        Object[] arguments = translatable.messageArguments().toArray();

        assertThat(SupportedLocales.all()).allSatisfy(locale -> {
            String raw = MESSAGES.getMessage(translatable.messageCode(), null, locale);
            String expected = POSITIONAL.matcher(raw).find() ? raw.replace("''", "'") : raw;
            String rendered = MESSAGES.getMessage(translatable.messageCode(), arguments, locale);

            assertThat(apostrophes(rendered)).as("apóstrofos de %s en %s", translatable.messageCode(), locale)
                    .isEqualTo(apostrophes(expected));
        });
    }

    private static long apostrophes(String text) {
        return text.chars().filter(character -> character == '\'').count();
    }
}
