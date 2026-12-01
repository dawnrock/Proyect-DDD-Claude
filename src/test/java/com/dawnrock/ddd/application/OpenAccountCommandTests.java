package com.dawnrock.ddd.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.math.BigDecimal;

import java.util.List;
import java.util.function.Function;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import com.dawnrock.ddd.support.CommandBuilders;

class OpenAccountCommandTests {

    private static CommandBuilders.OpenAccountBuilder validCommand() {
        return CommandBuilders.openAccount()
                .holderTaxId("12345678Z")
                .initialDeposit(new BigDecimal("100.00"));
    }

    @Test
    @DisplayName("Basta el documento y el depósito: nombre, correo y usuario quedan en blanco y la divisa es EUR")
    void theDocumentAndTheDepositAreEnough() {
        OpenAccountCommand command = validCommand().build();

        assertThat(command.holderTaxId()).isEqualTo("12345678Z");
        assertThat(command.holderName()).isEmpty();
        assertThat(command.holderEmail()).isEmpty();
        assertThat(command.ownerUsername()).isEmpty();
        assertThat(command.initialDeposit()).isEqualByComparingTo("100.00");
        assertThat(command.currency()).isEqualTo("EUR");
    }

    @Test
    @DisplayName("Una divisa ISO 4217 distinta de EUR se acepta: es el dominio quien la rechaza")
    void anIso4217CurrencyOtherThanEurIsAccepted() {
        assertThat(validCommand().currency("USD").build().currency()).isEqualTo("USD");
    }

    @Test
    @DisplayName("Los datos de un cliente nuevo se aceptan junto al documento")
    void aNewCustomersDataIsAccepted() {
        OpenAccountCommand command = validCommand()
                .holderName("Ada Lovelace").holderEmail("ada@example.com").ownerUsername("ada").build();

        assertThat(command.holderName()).isEqualTo("Ada Lovelace");
        assertThat(command.holderEmail()).isEqualTo("ada@example.com");
    }

    @ParameterizedTest
    @ValueSource(strings = {"ada", "ada@", "ada@example", "ada @example.com"})
    @DisplayName("Un correo indicado debe tener un formato válido")
    void aGivenEmailMustHaveAValidFormat(String email) {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> validCommand().holderEmail(email).build())
                .withMessage("El correo electrónico no es válido");
    }

    @ParameterizedTest
    @CsvSource({"0", "0.00", "-1", "-50.00"})
    @DisplayName("El depósito inicial debe ser positivo")
    void theInitialDepositMustBePositive(String deposit) {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> validCommand().initialDeposit(new BigDecimal(deposit)).build())
                .withMessage("El depósito inicial debe ser positivo");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "eur", "XYZ", "EU", "EURO"})
    @DisplayName("La divisa debe ser un código ISO 4217 válido")
    void theCurrencyMustBeAValidIso4217Code(String currency) {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> validCommand().currency(currency).build())
                .withMessage("La divisa %s no es un código ISO 4217 válido".formatted(currency));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   "})
    @DisplayName("El NIF del titular es obligatorio")
    void theHolderTaxIdIsRequired(String taxId) {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> validCommand().holderTaxId(taxId).build())
                .withMessage("El documento debe ser un DNI o un NIE");
    }

    @ParameterizedTest
    @ValueSource(strings = {"1234567Z", "123456789", "ABCDEFGHZ", "12345678-Z"})
    @DisplayName("El documento debe ser un DNI o un NIE")
    void theTaxIdMustBeADniOrANie(String taxId) {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> validCommand().holderTaxId(taxId).build())
                .withMessage("El documento debe ser un DNI o un NIE");
    }

    @Test
    @DisplayName("Un correo en blanco cuenta como no indicado; un usuario del titular en blanco, no: se rechaza")
    void aBlankEmailCountsAsNotGivenButABlankOwnerUsernameIsRejected() {
        assertThat(validCommand().holderEmail("   ").build().holderEmail()).isEqualTo("   ");
        assertThatIllegalArgumentException()
                .isThrownBy(() -> validCommand().ownerUsername("   ").build())
                .withMessage("El usuario del titular debe tener de 3 a 30 caracteres: minúsculas sin tildes ni ñ, dígitos, puntos, guiones bajos o guiones");
    }

    @Test
    @DisplayName("Con varios datos mal, se informa la primera regla en orden: documento, correo, usuario, divisa y depósito")
    void withSeveralWrongFieldsTheFirstRuleInOrderIsReported() {
        CommandBuilders.OpenAccountBuilder command = CommandBuilders.openAccount()
                .holderTaxId("x").holderEmail("x").ownerUsername("X").currency("eur").initialDeposit(BigDecimal.ZERO);
        List<Function<CommandBuilders.OpenAccountBuilder, CommandBuilders.OpenAccountBuilder>> fixes = List.of(
                b -> b.holderTaxId("12345678Z"), b -> b.holderEmail("ada@example.com"), b -> b.ownerUsername("ada"),
                b -> b.currency("EUR"));
        List<String> messages = List.of("El documento debe ser un DNI o un NIE", "El correo electrónico no es válido",
                "El usuario del titular debe tener de 3 a 30 caracteres: minúsculas sin tildes ni ñ, dígitos, puntos, guiones bajos o guiones", "La divisa eur no es un código ISO 4217 válido",
                "El depósito inicial debe ser positivo");

        for (int i = 0; i < messages.size(); i++) {
            assertThatIllegalArgumentException().isThrownBy(command::build).withMessage(messages.get(i));
            if (i < fixes.size()) {
                fixes.get(i).apply(command);
            }
        }
    }

    @Test
    @DisplayName("El NIF admite espacios y minúsculas, que normaliza el dominio")
    void theTaxIdAcceptsSpacesAndLowerCase() {
        assertThat(validCommand().holderTaxId(" 12345678 z ").build().holderTaxId()).isEqualTo(" 12345678 z ");
    }

    /** El depósito inicial de las tres formas de abrir una cuenta se valida igual que el importe de un movimiento. */
    @Nested
    @DisplayName("Depósito inicial de cualquier apertura")
    class InitialDepositOfEveryOpening {

        private static final Function<String, Object> OPEN = deposit ->
                validCommand().initialDeposit(new BigDecimal(deposit)).build();

        private static final Function<String, Object> SIGN_UP = deposit -> SignUpCommand.of("Margaret Hamilton",
                "X1234567L", "margaret@example.com", "margaret", new BigDecimal(deposit));

        private static final Function<String, Object> ANOTHER = deposit -> OpenAnotherAccountCommand.of(new BigDecimal(deposit));

        @ParameterizedTest
        @ValueSource(strings = {"0.001", "0.004"})
        @DisplayName("Un depósito inicial que redondea a cero se rechaza en el command, antes de llegar al dominio")
        void anInitialDepositRoundingToZeroIsRejected(String deposit) {
            for (Function<String, Object> opening : List.of(OPEN, SIGN_UP, ANOTHER)) {
                assertThatIllegalArgumentException()
                        .isThrownBy(() -> opening.apply(deposit))
                        .withMessage("El depósito inicial debe ser positivo");
            }
        }

        @ParameterizedTest
        @ValueSource(strings = {"999999999.991", "1000000000.00"})
        @DisplayName("Un depósito inicial que supera el máximo de 999.999.999,99 se rechaza")
        void anInitialDepositAboveTheMaximumIsRejected(String deposit) {
            for (Function<String, Object> opening : List.of(OPEN, SIGN_UP, ANOTHER)) {
                assertThatIllegalArgumentException()
                        .isThrownBy(() -> opening.apply(deposit))
                        .withMessage("El depósito inicial no puede superar 999999999.99");
            }
        }

        @ParameterizedTest
        @ValueSource(strings = {"0.005", "999999999.99"})
        @DisplayName("Un depósito inicial entre el mínimo redondeado y el máximo se acepta: el mínimo de 50 EUR lo exige el dominio")
        void anInitialDepositWithinTheLimitsIsAccepted(String deposit) {
            for (Function<String, Object> opening : List.of(OPEN, SIGN_UP, ANOTHER)) {
                assertThat(opening.apply(deposit)).isNotNull();
            }
        }
    }

    @Nested
    @DisplayName("Mensaje del formato del usuario (#152)")
    class MensajeDelUsuario {

        private static final String FORMAT = "de 3 a 30 caracteres: minúsculas sin tildes ni ñ, dígitos, puntos, guiones bajos o guiones";

        @Test
        @DisplayName("Un usuario del titular mal formado se rechaza con un mensaje que nombra todos los caracteres aceptados")
        void aMalformedHolderUsernameNamesAllTheCharacters() {
            assertThatIllegalArgumentException()
                    .isThrownBy(() -> validCommand().holderName("Ada Lovelace").holderEmail("ada@example.com")
                            .ownerUsername("Ab").build())
                    .withMessage("El usuario del titular debe tener " + FORMAT);
        }

        @Test
        @DisplayName("Un usuario del alta mal formado se rechaza con un mensaje que nombra todos los caracteres aceptados")
        void aMalformedSignUpUsernameNamesAllTheCharacters() {
            assertThatIllegalArgumentException()
                    .isThrownBy(() -> SignUpCommand.of("Margaret Hamilton", "00000000T", "margaret@example.com", "Ab",
                            new BigDecimal("100.00")))
                    .withMessage("El usuario debe tener " + FORMAT);
        }
    }
}
