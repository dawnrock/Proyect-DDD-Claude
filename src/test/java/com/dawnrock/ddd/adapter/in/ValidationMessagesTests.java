package com.dawnrock.ddd.adapter.in;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Locale;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import jakarta.validation.constraints.NotBlank;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.context.MessageSourceAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.validation.autoconfigure.ValidationAutoConfiguration;
import org.springframework.context.i18n.LocaleContextHolder;

/**
 * Los mensajes de Bean Validation ({@code message = "{clave}"}) salen de los ficheros de mensajes de la aplicación, en
 * el idioma de la petición (#223, ADR 0029): el validador que monta Spring Boot ya consulta el {@code MessageSource},
 * así que no hace falta {@code ValidationMessages.properties}. Usa la misma configuración que
 * {@code application.properties}.
 */
class ValidationMessagesTests {

    private final ApplicationContextRunner context = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(MessageSourceAutoConfiguration.class,
                    ValidationAutoConfiguration.class))
            .withPropertyValues("spring.messages.basename=i18n/messages", "spring.messages.encoding=UTF-8",
                    "spring.messages.fallback-to-system-locale=false");

    @AfterEach
    void resetLocale() {
        LocaleContextHolder.resetLocaleContext();
    }

    @ParameterizedTest
    @CsvSource({"es, Este campo es obligatorio", "en, This field is required", "fr, Este campo es obligatorio"})
    @DisplayName("Una restricción con {clave} da el texto del idioma de la petición, y el español si no está soportado")
    void aConstraintWithAKeyGivesTheTextOfTheRequestLanguage(String language, String expected) {
        LocaleContextHolder.setLocale(Locale.of(language));

        context.run(app -> {
            Validator validator = app.getBean(Validator.class);

            assertThat(validator.validate(new Field(" ")))
                    .extracting(ConstraintViolation::getMessage)
                    .containsExactly(expected);
        });
    }

    /** Un dato de prueba con una restricción cuyo mensaje es una clave de los ficheros. */
    record Field(@NotBlank(message = "{validation.required}") String value) {
    }
}
