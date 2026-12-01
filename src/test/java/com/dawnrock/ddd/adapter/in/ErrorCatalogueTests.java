package com.dawnrock.ddd.adapter.in;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Currency;
import java.util.Locale;
import java.util.Properties;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.context.support.ResourceBundleMessageSource;

import com.dawnrock.ddd.domain.model.AccountNumber;
import com.dawnrock.ddd.domain.model.CurrencyMismatchException;
import com.dawnrock.ddd.domain.model.DuplicateAccountNumberException;
import com.dawnrock.ddd.domain.model.DuplicateCustomerException;
import com.dawnrock.ddd.domain.model.InsufficientInitialDepositException;
import com.dawnrock.ddd.domain.model.MonetaryAmount;
import com.dawnrock.ddd.domain.model.SameAccountTransferException;
import com.dawnrock.ddd.domain.model.TaxId;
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

    static Stream<RuntimeException> samples() {
        AccountNumber account = new AccountNumber("ES9121000418450200051332");
        return Stream.of(
                new CurrencyMismatchException(Currency.getInstance("EUR"), Currency.getInstance("GBP")),
                new DuplicateAccountNumberException(account),
                new DuplicateCustomerException(new TaxId("12345678Z")),
                new InsufficientInitialDepositException(MonetaryAmount.euros("10.00"), MonetaryAmount.euros("50.00")),
                new SameAccountTransferException(account));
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
}
