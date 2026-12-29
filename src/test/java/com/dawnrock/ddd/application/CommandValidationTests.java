package com.dawnrock.ddd.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.math.BigDecimal;
import java.time.Duration;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.dawnrock.ddd.domain.model.InvalidValueException;

/** Comprobaciones de formato con nombre que comparten los commands (#181). */
class CommandValidationTests {

    private static final String DIGITS = "\\d{3}";

    @Test
    @DisplayName("Un texto que cumple el patrón pasa; si no lo cumple, se rechaza con el mensaje dado")
    void aTextMustMatchThePatternOrIsRejectedWithTheGivenMessage() {
        assertThatNoException().isThrownBy(() -> CommandValidation.requireMatching("123", DIGITS, "test.bad", "Mal"));
        assertThatIllegalArgumentException()
                .isThrownBy(() -> CommandValidation.requireMatching("12a", DIGITS, "test.bad", "Mal"))
                .withMessage("Mal");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "123"})
    @DisplayName("Un texto opcional vacío pasa sin mirar el patrón; uno que lo cumple, también")
    void anOptionalTextThatIsEmptyOrMatchesPasses(String value) {
        assertThatNoException().isThrownBy(() -> CommandValidation.requireMatchingIfPresent(value, DIGITS, "test.bad", "Mal"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"   ", "12a"})
    @DisplayName("Un texto opcional en blanco o que no cumple el patrón se rechaza con el mensaje dado")
    void anOptionalTextThatIsBlankOrDoesNotMatchIsRejected(String value) {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> CommandValidation.requireMatchingIfPresent(value, DIGITS, "test.bad", "Mal"))
                .withMessage("Mal");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "123"})
    @DisplayName("Con la variante que admite blancos, un texto vacío o en blanco cuenta como no indicado")
    void withTheBlankVariantAnEmptyOrBlankTextCountsAsNotGiven(String value) {
        assertThatNoException().isThrownBy(() -> CommandValidation.requireMatchingUnlessBlank(value, DIGITS, "test.bad", "Mal"));
        assertThatIllegalArgumentException()
                .isThrownBy(() -> CommandValidation.requireMatchingUnlessBlank("12a", DIGITS, "test.bad", "Mal"))
                .withMessage("Mal");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   "})
    @DisplayName("Un texto obligatorio vacío o en blanco se rechaza con el mensaje dado")
    void aRequiredTextThatIsBlankIsRejected(String value) {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> CommandValidation.requireNotBlank(value, "test.required", "Obligatorio"))
                .withMessage("Obligatorio");
        assertThatNoException().isThrownBy(() -> CommandValidation.requireNotBlank("Ada", "test.required", "Obligatorio"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "eur", "XYZ", "EURO"})
    @DisplayName("Una divisa que no es un código ISO 4217 se rechaza con el mensaje de divisa")
    void aCurrencyThatIsNotIso4217IsRejected(String currency) {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> CommandValidation.requireIsoCurrency(currency))
                .withMessage("La divisa %s no es un código ISO 4217 válido".formatted(currency));
        assertThatNoException().isThrownBy(() -> CommandValidation.requireIsoCurrency("USD"));
    }

    @Nested
    @DisplayName("Al validar la magnitud de un importe")
    class AmountMagnitude {

        @Test
        @DisplayName("Un importe con un exponente enorme se rechaza por pasarse del máximo, no con un error aritmético")
        void aHugeExponentAmountIsRejectedAsOverMaxNotWithAnArithmeticError() {
            BigDecimal huge = new BigDecimal("1E1000000000");
            assertThatExceptionOfType(InvalidValueException.class)
                    .isThrownBy(() -> CommandValidation.requireValidMovement(huge, "EUR"))
                    .satisfies(e -> assertThat(e.messageCode()).isEqualTo("validation.amount.max"));
            assertThatExceptionOfType(InvalidValueException.class)
                    .isThrownBy(() -> CommandValidation.requireValidInitialDeposit(huge, "EUR"))
                    .satisfies(e -> assertThat(e.messageCode()).isEqualTo("validation.initial-deposit.max"));
        }

        @Test
        @DisplayName("Un importe en divisa con un exponente enorme también se rechaza sin error aritmético")
        void aHugeExponentForeignAmountIsRejectedWithoutAnArithmeticError() {
            assertThatExceptionOfType(InvalidValueException.class)
                    .isThrownBy(() -> CommandValidation.requireValidForeignAmount(new BigDecimal("1E1000000000"), "EUR"))
                    .satisfies(e -> assertThat(e.messageCode()).isEqualTo("validation.journal-entry.foreign-amount"));
        }

        @Test
        @DisplayName("Un importe desorbitado se rechaza enseguida, sin expandirlo a un entero gigante")
        void aHugeAmountIsRejectedPromptlyWithoutExpandingIt() {
            assertTimeoutPreemptively(Duration.ofSeconds(10), () -> assertThatExceptionOfType(InvalidValueException.class)
                    .isThrownBy(() -> CommandValidation.requireValidMovement(new BigDecimal("1E50000000"), "EUR")));
        }

        @ParameterizedTest
        @ValueSource(strings = {"0.005", "100.00", "999999999.99"})
        @DisplayName("Un importe válido en el rango permitido se acepta")
        void aValidAmountInRangeIsAccepted(String amount) {
            assertThatNoException()
                    .isThrownBy(() -> CommandValidation.requireValidMovement(new BigDecimal(amount), "EUR"));
        }

        @ParameterizedTest
        @ValueSource(strings = {"0", "-5", "0.001"})
        @DisplayName("Un importe no positivo o que se redondea a cero se rechaza como no positivo")
        void aNonPositiveOrRoundsToZeroAmountIsRejectedAsNonPositive(String amount) {
            assertThatExceptionOfType(InvalidValueException.class)
                    .isThrownBy(() -> CommandValidation.requireValidMovement(new BigDecimal(amount), "EUR"))
                    .satisfies(e -> assertThat(e.messageCode()).isEqualTo("validation.amount.positive"));
        }

        @Test
        @DisplayName("Un importe por encima del máximo técnico se rechaza por pasarse del máximo")
        void anAmountAboveTheTechnicalMaximumIsRejectedAsOverMax() {
            assertThatExceptionOfType(InvalidValueException.class)
                    .isThrownBy(() -> CommandValidation.requireValidMovement(new BigDecimal("1000000000"), "EUR"))
                    .satisfies(e -> assertThat(e.messageCode()).isEqualTo("validation.amount.max"));
        }

        @Test
        @DisplayName("Un importe justo por debajo del umbral de redondeo se rechaza; en el umbral exacto se acepta")
        void anAmountJustBelowTheRoundingThresholdIsRejectedAndAtItIsAccepted() {
            assertThatExceptionOfType(InvalidValueException.class)
                    .isThrownBy(() -> CommandValidation.requireValidMovement(new BigDecimal("0.00499"), "EUR"))
                    .satisfies(e -> assertThat(e.messageCode()).isEqualTo("validation.amount.positive"));
            assertThatNoException()
                    .isThrownBy(() -> CommandValidation.requireValidMovement(new BigDecimal("0.005"), "EUR"));
        }

        @Test
        @DisplayName("En yenes (sin decimales), 0,5 se acepta porque redondea a 1 y 0,49 se rechaza por redondear a cero")
        void inYenHalfIsAcceptedAndLessThanHalfIsRejected() {
            assertThatNoException()
                    .isThrownBy(() -> CommandValidation.requireValidMovement(new BigDecimal("0.5"), "JPY"));
            assertThatExceptionOfType(InvalidValueException.class)
                    .isThrownBy(() -> CommandValidation.requireValidMovement(new BigDecimal("0.49"), "JPY"))
                    .satisfies(e -> assertThat(e.messageCode()).isEqualTo("validation.amount.positive"));
        }

        @Test
        @DisplayName("Un importe en divisa que se redondea a cero se rechaza, y en su umbral se acepta")
        void aForeignAmountRoundingToZeroIsRejectedAndAtItsThresholdIsAccepted() {
            assertThatExceptionOfType(InvalidValueException.class)
                    .isThrownBy(() -> CommandValidation.requireValidForeignAmount(new BigDecimal("0.001"), "EUR"))
                    .satisfies(e -> assertThat(e.messageCode()).isEqualTo("validation.journal-entry.foreign-amount"));
            assertThatNoException()
                    .isThrownBy(() -> CommandValidation.requireValidForeignAmount(new BigDecimal("0.005"), "EUR"));
        }
    }
}
