package com.dawnrock.ddd.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import java.math.BigDecimal;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.dawnrock.ddd.domain.model.InvalidValueException;

/**
 * La validación de los commands rechaza con {@link InvalidValueException} (sigue siendo un
 * {@code IllegalArgumentException}) y un código por regla (#224, ADR 0029). Las claves {@code validation.*} las comparte
 * la anotación de Bean Validation de los adaptadores, así que no llevan datos.
 */
class CommandValidationCodesTests {

    private static final UUID ID = UUID.fromString("11111111-2222-3333-4444-555555555555");
    private static final BigDecimal TEN = new BigDecimal("10.00");

    @Nested
    @DisplayName("Importes y divisas")
    class AmountsAndCurrencies {

        @ParameterizedTest
        @CsvSource({"0.00, validation.amount.positive", "1000000000.00, validation.amount.max"})
        @DisplayName("un importe de un movimiento fuera de rango")
        void aMovementAmountOutOfRange(BigDecimal amount, String code) {
            assertCode(() -> DepositCommand.of(ID, amount), code);
        }

        @ParameterizedTest
        @CsvSource({"0.00, validation.initial-deposit.positive", "1000000000.00, validation.initial-deposit.max"})
        @DisplayName("un depósito inicial fuera de rango")
        void anInitialDepositOutOfRange(BigDecimal amount, String code) {
            assertCode(() -> OpenAccountCommand.forHolder("12345678Z", amount), code);
        }

        @Test
        @DisplayName("una divisa que no es ISO 4217 lleva la divisa")
        void aCurrencyThatIsNotIsoCarriesTheCurrency() {
            InvalidValueException error = assertCode(() -> new DepositCommand(ID, TEN, "XXZ"), "error.currency.invalid");

            assertThat(error.messageArguments()).containsExactly("XXZ");
        }
    }

    @Nested
    @DisplayName("Datos del cliente")
    class CustomerData {

        @Test
        @DisplayName("un documento mal formado")
        void aMalformedDocument() {
            assertCode(() -> OpenAccountCommand.forHolder("123", TEN), OpenAccountCommand.TAX_ID_CODE);
            assertThat(OpenAccountCommand.TAX_ID_CODE).isEqualTo("validation.tax-id.format");
        }

        @Test
        @DisplayName("un correo, un usuario o un nombre mal formados en el alta")
        void aMalformedEmailUsernameOrNameOnSignUp() {
            assertCode(() -> SignUpCommand.of("Ada", "12345678Z", "no-es-correo", "ada", TEN),
                    SignUpCommand.EMAIL_CODE);
            assertCode(() -> SignUpCommand.of("Ada", "12345678Z", "ada@example.com", "Ada!", TEN),
                    OpenAccountCommand.USERNAME_CODE);
            assertCode(() -> SignUpCommand.of(" ", "12345678Z", "ada@example.com", "ada", TEN),
                    "validation.full-name.required");
            assertThat(SignUpCommand.EMAIL_CODE).isEqualTo("validation.email.format");
            assertThat(OpenAccountCommand.USERNAME_CODE).isEqualTo("validation.username.format");
        }

        @Test
        @DisplayName("un usuario del titular mal formado en la apertura del administrador")
        void aMalformedOwnerUsernameOnAdminOpening() {
            assertCode(() -> OpenAccountCommand.of("Ada", "12345678Z", "ada@example.com", TEN, "Ada!"),
                    OpenAccountCommand.OWNER_USERNAME_CODE);
            assertThat(OpenAccountCommand.OWNER_USERNAME_CODE).isEqualTo("validation.owner-username.format");
        }
    }

    @Test
    @DisplayName("Una cuenta de destino que no es ES y 22 dígitos lleva lo escrito")
    void aTargetAccountThatIsNotEsAnd22DigitsCarriesWhatWasTyped() {
        InvalidValueException error = assertCode(() -> TransferCommand.of(ID, "FR76", TEN),
                "error.target-account-number.invalid");

        assertThat(error.messageArguments()).containsExactly("FR76");
    }

    static InvalidValueException assertCode(Runnable action, String code) {
        InvalidValueException error = catchThrowableOfType(InvalidValueException.class, action::run);

        assertThat(error).as("lanza InvalidValueException").isNotNull();
        assertThat(error.messageCode()).isEqualTo(code);
        return error;
    }
}
