package com.dawnrock.ddd.application;

import static com.dawnrock.ddd.application.CommandValidationCodesTests.assertCode;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import com.dawnrock.ddd.domain.model.InvalidValueException;

/** El formato de los commands de los asientos manuales (#260): un código por regla, 400 en la API. */
class ManualEntryCommandsTests {

    private static final BigDecimal TEN = new BigDecimal("10.00");
    private static final ManualLineCommand DEBIT = ManualLineCommand.of("OPERATING_EXPENSES", "DEBIT", TEN);
    private static final ManualLineCommand CREDIT = ManualLineCommand.of("CASH", "CREDIT", TEN);

    private static ManualLineCommand line(String account, String side, BigDecimal amount, BigDecimal foreignAmount,
                                          String foreignCurrency) {
        return new ManualLineCommand(account, side, amount, Optional.ofNullable(foreignAmount),
                Optional.ofNullable(foreignCurrency));
    }

    @Nested
    @DisplayName("Una línea de asiento manual")
    class Line {

        @Test
        @DisplayName("Una línea correcta se acepta, con o sin importe en divisa")
        void aValidLineIsAccepted() {
            assertThat(ManualLineCommand.of("CASH", "DEBIT", TEN).foreignAmount()).isEmpty();
            ManualLineCommand position = line("FOREIGN_CURRENCY_POSITION", "DEBIT", TEN, new BigDecimal("8.50"), "GBP");
            assertThat(position.foreignAmount()).contains(new BigDecimal("8.50"));
            assertThat(position.foreignCurrency()).contains("GBP");
        }

        @ParameterizedTest
        @ValueSource(strings = {"CUSTOMER_DEPOSITS", "UNREALIZED_FX_GAINS", "UNREALIZED_FX_LOSSES", "PETTY_CASH", "cash", ""})
        @DisplayName("una cuenta que no es de las admitidas, incluidos los depósitos de clientes y las de revalorización")
        void anAccountThatIsNotAllowed(String account) {
            assertCode(() -> ManualLineCommand.of(account, "DEBIT", TEN), "validation.journal-entry.account");
        }

        @ParameterizedTest
        @ValueSource(strings = {"LEFT", "debit", ""})
        @DisplayName("un lado que no es el debe ni el haber")
        void aSideThatIsNotDebitOrCredit(String side) {
            assertCode(() -> ManualLineCommand.of("CASH", side, TEN), "validation.journal-entry.side");
        }

        @ParameterizedTest
        @CsvSource({"0.00, validation.amount.positive", "-1.00, validation.amount.positive",
                "0.004, validation.amount.positive", "1000000000.00, validation.amount.max"})
        @DisplayName("un importe fuera de rango")
        void anAmountOutOfRange(BigDecimal amount, String code) {
            assertCode(() -> ManualLineCommand.of("CASH", "DEBIT", amount), code);
        }

        @Test
        @DisplayName("0,005 € es positivo después de redondear y 999 999 999,99 € es el máximo")
        void theAmountIsCheckedAfterRoundingAndTheMaximumIsInclusive() {
            assertThat(ManualLineCommand.of("CASH", "DEBIT", new BigDecimal("0.005")).amount()).isNotNull();
            assertThat(ManualLineCommand.of("CASH", "DEBIT", new BigDecimal("999999999.99")).amount()).isNotNull();
        }

        @ParameterizedTest
        @CsvSource({"0.00, GBP", "-5.00, GBP", "0.004, GBP", "1000000000.00, GBP", "0.4, JPY"})
        @DisplayName("un importe en divisa que no es positivo después de redondear a su divisa, o demasiado grande")
        void aForeignAmountOutOfRange(BigDecimal foreignAmount, String currency) {
            assertCode(() -> line("FOREIGN_CURRENCY_POSITION", "DEBIT", TEN, foreignAmount, currency),
                    "validation.journal-entry.foreign-amount");
        }

        @Test
        @DisplayName("0,5 JPY es positivo después de redondear a los decimales del yen")
        void halfAYenIsPositiveAfterRounding() {
            assertThat(line("FOREIGN_CURRENCY_POSITION", "DEBIT", TEN, new BigDecimal("0.5"), "JPY")).isNotNull();
        }

        @Test
        @DisplayName("un importe en divisa sin divisa, o una divisa sin importe")
        void aForeignAmountWithoutCurrencyOrTheOtherWayRound() {
            assertCode(() -> line("FOREIGN_CURRENCY_POSITION", "DEBIT", TEN, new BigDecimal("8.50"), null),
                    "validation.journal-entry.foreign-amount");
            assertCode(() -> line("FOREIGN_CURRENCY_POSITION", "DEBIT", TEN, null, "GBP"),
                    "validation.journal-entry.foreign-amount");
        }

        @Test
        @DisplayName("una divisa que no es ISO 4217 lleva la divisa")
        void aCurrencyThatIsNotIsoCarriesTheCurrency() {
            InvalidValueException error = assertCode(
                    () -> line("FOREIGN_CURRENCY_POSITION", "DEBIT", TEN, new BigDecimal("8.50"), "XXZ"),
                    "error.currency.invalid");

            assertThat(error.messageArguments()).containsExactly("XXZ");
        }

        @Test
        @DisplayName("Un importe en divisa en euros o en una cuenta que no es la posición lo decide el dominio, no el command")
        void ruleR43IsTheDomainsNotTheCommands() {
            assertThat(line("FOREIGN_CURRENCY_POSITION", "DEBIT", TEN, new BigDecimal("8.50"), "EUR")).isNotNull();
            assertThat(line("CASH", "DEBIT", TEN, new BigDecimal("8.50"), "GBP")).isNotNull();
        }

        @Test
        @DisplayName("Los campos son obligatorios")
        void theFieldsAreRequired() {
            assertThatNullPointerException().isThrownBy(() -> ManualLineCommand.of(null, "DEBIT", TEN));
            assertThatNullPointerException().isThrownBy(() -> ManualLineCommand.of("CASH", null, TEN));
            assertThatNullPointerException().isThrownBy(() -> ManualLineCommand.of("CASH", "DEBIT", null));
        }
    }

    @Nested
    @DisplayName("Un asiento manual")
    class Entry {

        @Test
        @DisplayName("Con motivo y líneas se acepta, y of arma el de dos líneas de la web")
        void aValidEntryIsAccepted() {
            PostManualEntryCommand command = PostManualEntryCommand.of("Diferencia de caja", DEBIT, CREDIT);

            assertThat(command.lines()).containsExactly(DEBIT, CREDIT);
            assertThat(command.reason()).isEqualTo("Diferencia de caja");
        }

        @ParameterizedTest
        @ValueSource(strings = {"", "   "})
        @DisplayName("un motivo vacío o en blanco")
        void aBlankReason(String reason) {
            assertCode(() -> PostManualEntryCommand.of(reason, DEBIT, CREDIT), "validation.journal-entry.reason");
        }

        @Test
        @DisplayName("un motivo de más de 500 caracteres; con 500 se acepta")
        void aReasonOfMoreThanFiveHundredCharacters() {
            assertThat(PostManualEntryCommand.of("a".repeat(500), DEBIT, CREDIT).reason()).hasSize(500);
            assertCode(() -> PostManualEntryCommand.of("a".repeat(501), DEBIT, CREDIT),
                    "validation.journal-entry.reason");
            assertThat(PostManualEntryCommand.MAX_REASON_LENGTH).isEqualTo(500);
        }

        @Test
        @DisplayName("más de 20 líneas; con 20 se acepta")
        void moreThanTwentyLines() {
            assertThat(new PostManualEntryCommand("Ajuste", Collections.nCopies(20, DEBIT)).lines()).hasSize(20);
            assertCode(() -> new PostManualEntryCommand("Ajuste", Collections.nCopies(21, DEBIT)),
                    "validation.journal-entry.lines-max");
        }

        @Test
        @DisplayName("Menos de dos líneas no lo decide el command sino el dominio (R38)")
        void fewerThanTwoLinesIsTheDomainsRule() {
            assertThat(new PostManualEntryCommand("Ajuste", List.of()).lines()).isEmpty();
            assertThat(new PostManualEntryCommand("Ajuste", List.of(DEBIT)).lines()).hasSize(1);
        }

        @Test
        @DisplayName("Los campos son obligatorios")
        void theFieldsAreRequired() {
            assertThatNullPointerException().isThrownBy(() -> new PostManualEntryCommand(null, List.of(DEBIT)));
            assertThatNullPointerException().isThrownBy(() -> new PostManualEntryCommand("Ajuste", null));
        }
    }

    @Nested
    @DisplayName("Una anulación")
    class Reversal {

        @Test
        @DisplayName("Con id y motivo se acepta")
        void aValidReversalIsAccepted() {
            UUID id = UUID.randomUUID();

            assertThat(new ReverseEntryCommand(id, "Error").entryId()).isEqualTo(id);
        }

        @ParameterizedTest
        @ValueSource(strings = {"", "  "})
        @DisplayName("un motivo vacío o en blanco")
        void aBlankReason(String reason) {
            assertCode(() -> new ReverseEntryCommand(UUID.randomUUID(), reason), "validation.journal-entry.reason");
        }

        @Test
        @DisplayName("un motivo de más de 500 caracteres")
        void aReasonOfMoreThanFiveHundredCharacters() {
            assertThat(new ReverseEntryCommand(UUID.randomUUID(), "a".repeat(500)).reason()).hasSize(500);
            assertCode(() -> new ReverseEntryCommand(UUID.randomUUID(), "a".repeat(501)),
                    "validation.journal-entry.reason");
        }

        @Test
        @DisplayName("Los campos son obligatorios")
        void theFieldsAreRequired() {
            assertThatNullPointerException().isThrownBy(() -> new ReverseEntryCommand(null, "Error"));
            assertThatNullPointerException().isThrownBy(() -> new ReverseEntryCommand(UUID.randomUUID(), null));
        }
    }
}
