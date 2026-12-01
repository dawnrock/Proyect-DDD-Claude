package com.dawnrock.ddd.adapter.in;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.context.support.ResourceBundleMessageSource;

import com.dawnrock.ddd.domain.model.AccountNumber;
import com.dawnrock.ddd.domain.model.InvalidValueException;
import com.dawnrock.ddd.domain.model.SameAccountTransferException;

/**
 * El único traductor de errores (#224, ADR 0029): un error {@code Translatable} sale en el idioma de la petición; si
 * falta su clave o no es traducible, se muestra su texto en español.
 */
class ErrorMessagesTests {

    private static final AccountNumber ACCOUNT = new AccountNumber("ES9121000418450200051332");

    private final ErrorMessages messages = new ErrorMessages(bundles());

    @AfterEach
    void resetLocale() {
        LocaleContextHolder.resetLocaleContext();
    }

    @Test
    @DisplayName("Un error traducible sale en el idioma de la petición, con sus datos")
    void aTranslatableErrorComesInTheRequestLanguage() {
        var error = new SameAccountTransferException(ACCOUNT);

        LocaleContextHolder.setLocale(Locale.ENGLISH);
        assertThat(messages.of(error)).isEqualTo("You cannot transfer to the same account: ES9121000418450200051332");
        LocaleContextHolder.setLocale(Locale.of("es"));
        assertThat(messages.of(error)).isEqualTo("No se puede transferir a la misma cuenta: ES9121000418450200051332");
    }

    @Test
    @DisplayName("En un idioma no soportado sale en español")
    void inAnUnsupportedLanguageItComesInSpanish() {
        LocaleContextHolder.setLocale(Locale.FRENCH);

        assertThat(messages.of(new SameAccountTransferException(ACCOUNT)))
                .isEqualTo("No se puede transferir a la misma cuenta: ES9121000418450200051332");
    }

    @Test
    @DisplayName("Si su clave no está en los ficheros, sale su texto en español")
    void withoutAKeyItShowsItsSpanishText() {
        LocaleContextHolder.setLocale(Locale.ENGLISH);

        assertThat(messages.of(new InvalidValueException("no.such.key", "Texto en español de {0}", "prueba")))
                .isEqualTo("Texto en español de prueba");
    }

    @Test
    @DisplayName("Un error que no es traducible muestra su mensaje")
    void anErrorThatIsNotTranslatableShowsItsMessage() {
        LocaleContextHolder.setLocale(Locale.ENGLISH);

        assertThat(messages.of(new IllegalStateException("Mensaje interno"))).isEqualTo("Mensaje interno");
    }

    @Test
    @DisplayName("Los números de los datos salen con el formato del idioma")
    void numbersInTheDataFollowTheLanguage() {
        var error = new InvalidValueException("error.password.too-short", "La contraseña debe tener al menos {0} caracteres",
                1000);

        LocaleContextHolder.setLocale(Locale.ENGLISH);
        assertThat(messages.of(error)).isEqualTo("The password must have at least 1,000 characters");
        LocaleContextHolder.setLocale(Locale.of("es"));
        assertThat(messages.of(error)).isEqualTo("La contraseña debe tener al menos 1.000 caracteres");
    }

    @Test
    @DisplayName("Un texto fijo por su clave, con sus datos, en el idioma de la petición")
    void aFixedTextByItsKeyInTheRequestLanguage() {
        LocaleContextHolder.setLocale(Locale.ENGLISH);

        assertThat(messages.text("error.username.taken", "ada")).isEqualTo("Username ada already exists: choose another one");
    }

    /** Igual que {@code spring.messages.*} de {@code application.properties}. */
    private static ResourceBundleMessageSource bundles() {
        ResourceBundleMessageSource source = new ResourceBundleMessageSource();
        source.setBasename("i18n/messages");
        source.setDefaultEncoding(StandardCharsets.UTF_8.name());
        source.setFallbackToSystemLocale(false);
        return source;
    }
}
