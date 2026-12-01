package com.dawnrock.ddd.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Los valores que rechaza el dominio y que puede provocar el usuario (#224, ADR 0029) lanzan
 * {@link InvalidValueException}: sigue siendo un {@code IllegalArgumentException} (la API responde 400) y lleva un
 * código y sus datos para que el adaptador lo traduzca.
 */
class InvalidValueCodesTests {

    private static final TaxId TAX_ID = new TaxId("12345678Z");
    private static final AccountNumber MONA_BANK = new AccountNumber("ES8099990001450000000001");

    @Test
    @DisplayName("Un documento que no es DNI ni NIE")
    void aDocumentThatIsNeitherDniNorNie() {
        assertCode(() -> new TaxId("123"), "validation.tax-id.format");
    }

    @Test
    @DisplayName("Un documento con la letra de control equivocada lleva el documento")
    void aDocumentWithAWrongControlLetterCarriesTheDocument() {
        InvalidValueException error = assertCode(() -> new TaxId("12345678A"), "error.tax-id.control-letter");

        assertThat(error.messageArguments()).containsExactly("12345678A");
    }

    @Test
    @DisplayName("Un correo electrónico no válido")
    void anInvalidEmail() {
        assertCode(() -> new EmailAddress("no-es-un-correo"), "validation.email.format");
    }

    @Test
    @DisplayName("Un número de cuenta que no es un IBAN español lleva el número")
    void anAccountNumberThatIsNotASpanishIbanCarriesTheNumber() {
        InvalidValueException error = assertCode(() -> new AccountNumber("XX00"), "error.account-number.invalid");

        assertThat(error.messageArguments()).containsExactly("XX00");
    }

    @Test
    @DisplayName("Un nombre de cliente o de titular en blanco")
    void aBlankCustomerOrHolderName() {
        assertCode(() -> Customer.register(" ", TAX_ID, new EmailAddress("ada@example.com")),
                "error.customer.name-blank");
        assertCode(() -> AccountHolder.register(" ", TAX_ID, CustomerSegment.RETAIL), "error.holder.name-blank");
    }

    @Test
    @DisplayName("Al cambiar el número de cuenta, uno que no es de monA Bank o el mismo que ya tiene")
    void reassigningANumberThatIsNotMonABankOrTheSameOne() {
        CheckingAccount account = TestCheckingAccounts.open(MONA_BANK,
                AccountHolder.register("Ada Lovelace", TAX_ID, CustomerSegment.RETAIL), MonetaryAmount.euros("100.00"));

        assertCode(() -> account.reassignAccountNumber(new AccountNumber("ES9121000418450200051332")),
                "error.account-number.not-mona-bank");
        assertCode(() -> account.reassignAccountNumber(MONA_BANK), "error.account-number.unchanged");
    }

    @Test
    @DisplayName("Una operación con un importe que no es positivo lleva el importe")
    void anOperationWithANonPositiveAmountCarriesTheAmount() {
        CheckingAccount account = TestCheckingAccounts.open(MONA_BANK,
                AccountHolder.register("Ada Lovelace", TAX_ID, CustomerSegment.RETAIL), MonetaryAmount.euros("100.00"));

        InvalidValueException error = assertCode(() -> account.deposit(MonetaryAmount.euros("0.00")),
                "error.amount.not-positive");

        assertThat(error.messageArguments()).containsExactly("0.00 EUR");
    }

    private static InvalidValueException assertCode(Runnable action, String code) {
        InvalidValueException error = catchThrowableOfType(InvalidValueException.class, action::run);

        assertThat(error).as("lanza InvalidValueException").isNotNull().isInstanceOf(IllegalArgumentException.class);
        assertThat(error.messageCode()).isEqualTo(code);
        return error;
    }
}
