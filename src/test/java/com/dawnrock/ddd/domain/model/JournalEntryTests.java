package com.dawnrock.ddd.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Currency;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.dawnrock.ddd.domain.model.JournalSource.Kind;

class JournalEntryTests {

    private static final UUID ACCOUNT = UUID.randomUUID();
    private static final Instant NOW = Instant.parse("2026-12-06T10:00:00Z");
    private static final JournalSource SOURCE = new JournalSource(Kind.DEPOSIT, UUID.randomUUID());
    private static final JournalSource EXCHANGE = new JournalSource(Kind.CURRENCY_EXCHANGE, UUID.randomUUID());
    private static final MonetaryAmount POUNDS = new MonetaryAmount(new BigDecimal("100.00"),
            Currency.getInstance("GBP"));

    private static JournalEntry balanced() {
        return JournalEntry.post(SOURCE, ACCOUNT, NOW, List.of(
                JournalLine.debit(LedgerAccount.CASH, MonetaryAmount.euros("50.00")),
                JournalLine.credit(LedgerAccount.CUSTOMER_DEPOSITS, MonetaryAmount.euros("50.00"))));
    }

    @Nested
    @DisplayName("Un asiento cuadra (R38)")
    class Balance {

        @Test
        @DisplayName("Un asiento con el debe igual al haber se acepta y suma cada lado")
        void aBalancedEntryIsAccepted() {
            JournalEntry entry = balanced();

            assertThat(entry.debits()).isEqualTo(MonetaryAmount.euros("50.00"));
            assertThat(entry.credits()).isEqualTo(MonetaryAmount.euros("50.00"));
            assertThat(entry.lines()).hasSize(2);
            assertThat(entry.source()).isEqualTo(SOURCE);
            assertThat(entry.customerAccount()).contains(ACCOUNT);
            assertThat(entry.bookedAt()).isEqualTo(NOW);
        }

        @Test
        @DisplayName("Un asiento con varias líneas en un lado cuadra si las sumas son iguales")
        void anEntryWithSeveralLinesOnOneSideBalancesWhenTheSumsAreEqual() {
            JournalEntry entry = JournalEntry.post(EXCHANGE, ACCOUNT, NOW, List.of(
                    JournalLine.debit(LedgerAccount.FOREIGN_CURRENCY_POSITION, MonetaryAmount.euros("117.00"), POUNDS),
                    JournalLine.credit(LedgerAccount.CASH, MonetaryAmount.euros("116.42")),
                    JournalLine.credit(LedgerAccount.FX_INCOME, MonetaryAmount.euros("0.58"))));

            assertThat(entry.debits()).isEqualTo(entry.credits());
        }

        @Test
        @DisplayName("Un asiento descuadrado se rechaza")
        void anUnbalancedEntryIsRejected() {
            assertThatIllegalArgumentException().isThrownBy(() -> JournalEntry.post(SOURCE, ACCOUNT, NOW, List.of(
                    JournalLine.debit(LedgerAccount.CASH, MonetaryAmount.euros("50.00")),
                    JournalLine.credit(LedgerAccount.CUSTOMER_DEPOSITS, MonetaryAmount.euros("49.99")))));
        }

        @Test
        @DisplayName("Un asiento con una sola línea se rechaza")
        void anEntryWithASingleLineIsRejected() {
            assertThatIllegalArgumentException().isThrownBy(() -> JournalEntry.post(SOURCE, ACCOUNT, NOW, List.of(
                    JournalLine.debit(LedgerAccount.CASH, MonetaryAmount.euros("50.00")))));
        }

        @Test
        @DisplayName("Un asiento sin líneas se rechaza")
        void anEntryWithoutLinesIsRejected() {
            assertThatIllegalArgumentException()
                    .isThrownBy(() -> JournalEntry.post(SOURCE, ACCOUNT, NOW, List.of()));
        }

        @Test
        @DisplayName("Las líneas del asiento no se pueden modificar desde fuera")
        void theLinesCannotBeModifiedFromOutside() {
            JournalEntry entry = balanced();

            assertThatExceptionOfType(UnsupportedOperationException.class).isThrownBy(() -> entry.lines().clear());
        }
    }

    @Nested
    @DisplayName("Asientos de los sucesos (R39, R42)")
    class ForEvents {

        private final UUID transaction = UUID.randomUUID();
        private final MonetaryAmount fifty = MonetaryAmount.euros("50.00");

        @Test
        @DisplayName("Un ingreso de 50 € debita caja y acredita depósitos de clientes (R42)")
        void aDepositDebitsCashAndCreditsCustomerDeposits() {
            JournalEntry entry = JournalEntry.forDeposit(new MoneyDeposited(ACCOUNT, transaction, fifty, NOW));

            assertThat(entry.source()).isEqualTo(new JournalSource(Kind.DEPOSIT, transaction));
            assertThat(entry.customerAccount()).contains(ACCOUNT);
            assertThat(entry.bookedAt()).isEqualTo(NOW);
            assertThat(entry.lines()).containsExactly(
                    JournalLine.debit(LedgerAccount.CASH, fifty),
                    JournalLine.credit(LedgerAccount.CUSTOMER_DEPOSITS, fifty));
        }

        @Test
        @DisplayName("Una retirada de 50 € debita depósitos de clientes y acredita caja (R42)")
        void aWithdrawalDebitsCustomerDepositsAndCreditsCash() {
            JournalEntry entry = JournalEntry.forWithdrawal(new MoneyWithdrawn(ACCOUNT, transaction, fifty, NOW));

            assertThat(entry.source()).isEqualTo(new JournalSource(Kind.WITHDRAWAL, transaction));
            assertThat(entry.lines()).containsExactly(
                    JournalLine.debit(LedgerAccount.CUSTOMER_DEPOSITS, fifty),
                    JournalLine.credit(LedgerAccount.CASH, fifty));
        }

        @Test
        @DisplayName("El cambio de 100 GBP debita 117,00 y acredita 116,42 en caja y 0,58 en ingresos, con las 100 GBP")
        void theExchangeOfTheGoalDebitsTheMarketValueAndCreditsCashAndFxIncome() {
            UUID quote = UUID.randomUUID();
            MonetaryAmount pounds = new MonetaryAmount(new BigDecimal("100.00"), Currency.getInstance("GBP"));

            JournalEntry entry = JournalEntry.forCurrencyExchange(exchange(quote, pounds, "117.00", "116.42", "0.58"));

            assertThat(entry.source()).isEqualTo(new JournalSource(Kind.CURRENCY_EXCHANGE, quote));
            assertThat(entry.lines()).containsExactly(
                    JournalLine.debit(LedgerAccount.FOREIGN_CURRENCY_POSITION, MonetaryAmount.euros("117.00"), pounds),
                    JournalLine.credit(LedgerAccount.CASH, MonetaryAmount.euros("116.42")),
                    JournalLine.credit(LedgerAccount.FX_INCOME, MonetaryAmount.euros("0.58")));
            assertThat(entry.debits()).isEqualTo(entry.credits());
        }

        @Test
        @DisplayName("Un cambio sin margen solo tiene dos líneas")
        void anExchangeWithoutMarginHasOnlyTwoLines() {
            MonetaryAmount pounds = new MonetaryAmount(new BigDecimal("100.00"), Currency.getInstance("GBP"));

            JournalEntry entry = JournalEntry.forCurrencyExchange(
                    exchange(UUID.randomUUID(), pounds, "117.00", "117.00", "0.00"));

            assertThat(entry.lines()).extracting(JournalLine::account)
                    .containsExactly(LedgerAccount.FOREIGN_CURRENCY_POSITION, LedgerAccount.CASH);
        }

        private CurrencyExchanged exchange(UUID quote, MonetaryAmount original, String marketValue, String converted,
                                           String margin) {
            return new CurrencyExchanged(ACCOUNT, quote, original, new BigDecimal("1.17"),
                    new BigDecimal("1.16415000"), MonetaryAmount.euros(marketValue), MonetaryAmount.euros(converted),
                    MonetaryAmount.euros(margin), NOW);
        }
    }

    @Nested
    @DisplayName("Una línea de asiento (R38)")
    class Line {

        @Test
        @DisplayName("Un importe cero o negativo se rechaza")
        void aNonPositiveAmountIsRejected() {
            assertThatIllegalArgumentException()
                    .isThrownBy(() -> JournalLine.debit(LedgerAccount.CASH, MonetaryAmount.euros("0.00")));
            assertThatIllegalArgumentException()
                    .isThrownBy(() -> JournalLine.credit(LedgerAccount.CASH, MonetaryAmount.euros("-1.00")));
        }

        @Test
        @DisplayName("Un importe en otra divisa que el euro se rechaza")
        void anAmountInAnotherCurrencyThanEuroIsRejected() {
            MonetaryAmount pounds = new MonetaryAmount(new BigDecimal("10.00"), Currency.getInstance("GBP"));

            assertThatIllegalArgumentException().isThrownBy(() -> JournalLine.debit(LedgerAccount.CASH, pounds));
        }

        @Test
        @DisplayName("El importe en divisa extranjera debe ser positivo y no estar en euros")
        void theForeignAmountMustBePositiveAndNotInEuros() {
            MonetaryAmount euros = MonetaryAmount.euros("10.00");
            MonetaryAmount noPounds = new MonetaryAmount(BigDecimal.ZERO, Currency.getInstance("GBP"));

            assertThatIllegalArgumentException().isThrownBy(() -> JournalLine.debit(
                    LedgerAccount.FOREIGN_CURRENCY_POSITION, euros, euros));
            assertThatIllegalArgumentException().isThrownBy(() -> JournalLine.debit(
                    LedgerAccount.FOREIGN_CURRENCY_POSITION, euros, noPounds));
        }

        @Test
        @DisplayName("Una línea con importe en divisa lo conserva")
        void aLineWithAForeignAmountKeepsIt() {
            MonetaryAmount pounds = new MonetaryAmount(new BigDecimal("100.00"), Currency.getInstance("GBP"));

            JournalLine line = JournalLine.debit(LedgerAccount.FOREIGN_CURRENCY_POSITION,
                    MonetaryAmount.euros("117.00"), pounds);

            assertThat(line.foreignAmount()).contains(pounds);
            assertThat(JournalLine.credit(LedgerAccount.CASH, MonetaryAmount.euros("1.00")).foreignAmount())
                    .isEqualTo(Optional.empty());
        }

        @Test
        @DisplayName("Todos los datos de la línea son obligatorios")
        void everyFieldOfTheLineIsRequired() {
            assertThatNullPointerException().isThrownBy(() -> new JournalLine(null, EntrySide.DEBIT,
                    MonetaryAmount.euros("1.00"), Optional.empty()));
            assertThatNullPointerException().isThrownBy(() -> new JournalLine(LedgerAccount.CASH, null,
                    MonetaryAmount.euros("1.00"), Optional.empty()));
            assertThatNullPointerException().isThrownBy(() -> new JournalLine(LedgerAccount.CASH, EntrySide.DEBIT,
                    null, Optional.empty()));
        }
    }

    @Nested
    @DisplayName("Plan de cuentas")
    class ChartOfAccounts {

        @Test
        @DisplayName("Caja y posición en divisa son activo; depósitos de clientes, pasivo; ingresos por cambio, ingreso")
        void eachLedgerAccountHasItsNature() {
            assertThat(LedgerAccount.CASH.nature()).isEqualTo(LedgerAccount.Nature.ASSET);
            assertThat(LedgerAccount.FOREIGN_CURRENCY_POSITION.nature()).isEqualTo(LedgerAccount.Nature.ASSET);
            assertThat(LedgerAccount.CUSTOMER_DEPOSITS.nature()).isEqualTo(LedgerAccount.Nature.LIABILITY);
            assertThat(LedgerAccount.FX_INCOME.nature()).isEqualTo(LedgerAccount.Nature.INCOME);
            assertThat(LedgerAccount.CASH.isDebitNormal()).isTrue();
            assertThat(LedgerAccount.CUSTOMER_DEPOSITS.isDebitNormal()).isFalse();
            assertThat(LedgerAccount.FX_INCOME.isDebitNormal()).isFalse();
        }

        @Test
        @DisplayName("Los gastos de explotación son gasto y aumentan con el debe; los fondos propios, patrimonio y con el haber")
        void operatingExpensesAreAnExpenseAndBankEquityIsEquity() {
            assertThat(LedgerAccount.OPERATING_EXPENSES.nature()).isEqualTo(LedgerAccount.Nature.EXPENSE);
            assertThat(LedgerAccount.OPERATING_EXPENSES.isDebitNormal()).isTrue();
            assertThat(LedgerAccount.BANK_EQUITY.nature()).isEqualTo(LedgerAccount.Nature.EQUITY);
            assertThat(LedgerAccount.BANK_EQUITY.isDebitNormal()).isFalse();
        }

        @Test
        @DisplayName("Las ganancias no realizadas por divisa son ingreso y las pérdidas, gasto, cada una en su lado normal")
        void unrealizedFxGainsAreIncomeAndLossesAreExpense() {
            assertThat(LedgerAccount.UNREALIZED_FX_GAINS.nature()).isEqualTo(LedgerAccount.Nature.INCOME);
            assertThat(LedgerAccount.UNREALIZED_FX_GAINS.isDebitNormal()).isFalse();
            assertThat(LedgerAccount.UNREALIZED_FX_LOSSES.nature()).isEqualTo(LedgerAccount.Nature.EXPENSE);
            assertThat(LedgerAccount.UNREALIZED_FX_LOSSES.isDebitNormal()).isTrue();
        }
    }

    @Nested
    @DisplayName("Un asiento manual (R43)")
    class ManualEntries {

        private static final String REASON = "Diferencia de caja del arqueo";
        private static final String ADMIN = "admin";

        private List<JournalLine> cashDifference() {
            return List.of(
                    JournalLine.debit(LedgerAccount.OPERATING_EXPENSES, MonetaryAmount.euros("10.00")),
                    JournalLine.credit(LedgerAccount.CASH, MonetaryAmount.euros("10.00")));
        }

        private void assertRejectedWith(String code, List<JournalLine> lines, String reason) {
            assertThatExceptionOfType(InvalidJournalEntryException.class)
                    .isThrownBy(() -> JournalEntry.postManual(lines, reason, ADMIN, NOW))
                    .satisfies(error -> assertThat(error.messageCode()).isEqualTo(code));
        }

        @Test
        @DisplayName("Un asiento manual cuadrado y con motivo se asienta, con quien lo asienta y sin cuenta de cliente")
        void aBalancedManualEntryWithAReasonIsPosted() {
            JournalEntry entry = JournalEntry.postManual(cashDifference(), REASON, ADMIN, NOW);

            assertThat(entry.source()).isEqualTo(new JournalSource(Kind.MANUAL, entry.id()));
            assertThat(entry.customerAccount()).isEmpty();
            assertThat(entry.reason()).contains(REASON);
            assertThat(entry.postedBy()).contains(ADMIN);
            assertThat(entry.bookedAt()).isEqualTo(NOW);
            assertThat(entry.lines()).containsExactlyElementsOf(cashDifference());
            assertThat(entry.debits()).isEqualTo(entry.credits());
        }

        @Test
        @DisplayName("Un asiento manual puede tener más de dos líneas y mover la posición en divisa con su importe en divisa")
        void aManualEntryMayHaveSeveralLinesAndMoveThePosition() {
            JournalEntry entry = JournalEntry.postManual(List.of(
                    JournalLine.debit(LedgerAccount.FOREIGN_CURRENCY_POSITION, MonetaryAmount.euros("117.00"), POUNDS),
                    JournalLine.credit(LedgerAccount.CASH, MonetaryAmount.euros("100.00")),
                    JournalLine.credit(LedgerAccount.BANK_EQUITY, MonetaryAmount.euros("17.00"))), REASON, ADMIN, NOW);

            assertThat(entry.lines()).hasSize(3);
        }

        @Test
        @DisplayName("Un asiento manual descuadrado se rechaza con su código")
        void anUnbalancedManualEntryIsRejected() {
            assertRejectedWith("error.journal-entry.unbalanced", List.of(
                    JournalLine.debit(LedgerAccount.OPERATING_EXPENSES, MonetaryAmount.euros("10.00")),
                    JournalLine.credit(LedgerAccount.CASH, MonetaryAmount.euros("9.99"))), REASON);
        }

        @Test
        @DisplayName("Un asiento manual con menos de dos líneas se rechaza con su código")
        void aManualEntryWithFewerThanTwoLinesIsRejected() {
            assertRejectedWith("error.journal-entry.lines",
                    List.of(JournalLine.debit(LedgerAccount.CASH, MonetaryAmount.euros("10.00"))), REASON);
            assertRejectedWith("error.journal-entry.lines", List.of(), REASON);
        }

        @Test
        @DisplayName("Un asiento manual no puede tocar los depósitos de clientes")
        void aManualEntryCannotTouchCustomerDeposits() {
            assertRejectedWith("error.journal-entry.customer-deposits", List.of(
                    JournalLine.debit(LedgerAccount.CUSTOMER_DEPOSITS, MonetaryAmount.euros("10.00")),
                    JournalLine.credit(LedgerAccount.CASH, MonetaryAmount.euros("10.00"))), REASON);
        }

        @ParameterizedTest
        @ValueSource(strings = {"", "   "})
        @DisplayName("Un asiento manual sin motivo, o con uno en blanco, se rechaza")
        void aManualEntryWithoutAReasonIsRejected(String reason) {
            assertRejectedWith("error.journal-entry.reason", cashDifference(), reason);
        }

        @Test
        @DisplayName("El motivo admite 500 caracteres y no 501")
        void theReasonAllowsFiveHundredCharactersButNotMore() {
            assertThat(JournalEntry.postManual(cashDifference(), "a".repeat(500), ADMIN, NOW).reason())
                    .hasValueSatisfying(reason -> assertThat(reason).hasSize(500));
            assertRejectedWith("error.journal-entry.reason", cashDifference(), "a".repeat(501));
        }

        @Test
        @DisplayName("Una línea de la posición en divisa sin importe en divisa se rechaza")
        void aPositionLineWithoutAForeignAmountIsRejected() {
            assertRejectedWith("error.journal-entry.foreign-amount", List.of(
                    JournalLine.debit(LedgerAccount.FOREIGN_CURRENCY_POSITION, MonetaryAmount.euros("10.00")),
                    JournalLine.credit(LedgerAccount.CASH, MonetaryAmount.euros("10.00"))), REASON);
        }

        @Test
        @DisplayName("Un importe en divisa en otra cuenta que la posición se rechaza")
        void aForeignAmountOnAnotherAccountIsRejected() {
            assertRejectedWith("error.journal-entry.foreign-amount", List.of(
                    JournalLine.debit(LedgerAccount.CASH, MonetaryAmount.euros("10.00"), POUNDS),
                    JournalLine.credit(LedgerAccount.BANK_EQUITY, MonetaryAmount.euros("10.00"))), REASON);
        }

        @Test
        @DisplayName("Un importe en divisa en euros se rechaza con el código del importe en divisa")
        void aForeignAmountInEurosIsRejectedWithItsCode() {
            assertThatExceptionOfType(InvalidJournalEntryException.class).isThrownBy(() -> JournalLine.manual(
                    LedgerAccount.FOREIGN_CURRENCY_POSITION, EntrySide.DEBIT, MonetaryAmount.euros("10.00"),
                    Optional.of(MonetaryAmount.euros("10.00"))))
                    .satisfies(error -> assertThat(error.messageCode()).isEqualTo("error.journal-entry.foreign-amount"));
        }

        @Test
        @DisplayName("Quien asienta es obligatorio")
        void whoPostsItIsRequired() {
            assertThatNullPointerException()
                    .isThrownBy(() -> JournalEntry.postManual(cashDifference(), REASON, null, NOW));
        }

        @Test
        @DisplayName("Un asiento manual guardado que no cumple R43 no se reconstituye")
        void aStoredManualEntryThatBreaksR43IsNotReconstituted() {
            JournalSource source = new JournalSource(Kind.MANUAL, UUID.randomUUID());
            List<JournalLine> onCustomerDeposits = List.of(
                    JournalLine.debit(LedgerAccount.CUSTOMER_DEPOSITS, MonetaryAmount.euros("10.00")),
                    JournalLine.credit(LedgerAccount.CASH, MonetaryAmount.euros("10.00")));

            assertThatIllegalStateException().isThrownBy(() -> JournalEntry.reconstitute(source.id(), source,
                    Optional.empty(), NOW, onCustomerDeposits, Optional.of(REASON), Optional.of(ADMIN)));
            assertThatIllegalStateException().isThrownBy(() -> JournalEntry.reconstitute(source.id(), source,
                    Optional.empty(), NOW, cashDifference(), Optional.empty(), Optional.of(ADMIN)));
            assertThatIllegalStateException().isThrownBy(() -> JournalEntry.reconstitute(source.id(), source,
                    Optional.of(ACCOUNT), NOW, cashDifference(), Optional.of(REASON), Optional.of(ADMIN)));
            assertThatIllegalStateException().isThrownBy(() -> JournalEntry.reconstitute(UUID.randomUUID(), source,
                    Optional.empty(), NOW, cashDifference(), Optional.of(REASON), Optional.of(ADMIN)));
        }

        @Test
        @DisplayName("Un asiento manual guardado se reconstituye igual")
        void aStoredManualEntryIsReconstitutedAsIs() {
            JournalEntry entry = JournalEntry.postManual(cashDifference(), REASON, ADMIN, NOW);

            JournalEntry loaded = JournalEntry.reconstitute(entry.id(), entry.source(), entry.customerAccount(),
                    entry.bookedAt(), entry.lines(), entry.reason(), entry.postedBy());

            assertThat(loaded.reason()).isEqualTo(entry.reason());
            assertThat(loaded.postedBy()).isEqualTo(entry.postedBy());
            assertThat(loaded.lines()).isEqualTo(entry.lines());
        }

        @Test
        @DisplayName("Un asiento automático no lleva motivo ni autor, y uno guardado con ellos no se reconstituye")
        void anAutomaticEntryHasNeitherReasonNorAuthor() {
            JournalEntry entry = balanced();

            assertThat(entry.reason()).isEmpty();
            assertThat(entry.postedBy()).isEmpty();
            assertThatIllegalStateException().isThrownBy(() -> JournalEntry.reconstitute(entry.id(), SOURCE,
                    entry.customerAccount(), NOW, entry.lines(), Optional.of(REASON), Optional.of(ADMIN)));
            assertThatIllegalStateException().isThrownBy(() -> JournalEntry.reconstitute(entry.id(), SOURCE,
                    Optional.empty(), NOW, entry.lines(), Optional.empty(), Optional.empty()));
        }
    }

    @Nested
    @DisplayName("La anulación de un asiento manual (R44)")
    class Reversal {

        private static final Instant LATER = Instant.parse("2026-12-07T09:00:00Z");

        private JournalEntry aManualEntry() {
            return JournalEntry.postManual(List.of(
                    JournalLine.debit(LedgerAccount.FOREIGN_CURRENCY_POSITION, MonetaryAmount.euros("117.00"), POUNDS),
                    JournalLine.credit(LedgerAccount.CASH, MonetaryAmount.euros("100.00")),
                    JournalLine.credit(LedgerAccount.BANK_EQUITY, MonetaryAmount.euros("17.00"))),
                    "Ajuste de la posición", "admin", NOW);
        }

        @Test
        @DisplayName("La anulación tiene las mismas líneas con los lados cambiados, en el mismo orden, y cuadra")
        void theReversalSwapsEverySideAndBalances() {
            JournalEntry original = aManualEntry();

            JournalEntry reversal = original.reverse("Error al teclear el importe", "other-admin", LATER);

            assertThat(reversal.lines()).containsExactly(
                    new JournalLine(LedgerAccount.FOREIGN_CURRENCY_POSITION, EntrySide.CREDIT,
                            MonetaryAmount.euros("117.00"), Optional.of(POUNDS)),
                    JournalLine.debit(LedgerAccount.CASH, MonetaryAmount.euros("100.00")),
                    JournalLine.debit(LedgerAccount.BANK_EQUITY, MonetaryAmount.euros("17.00")));
            assertThat(reversal.debits()).isEqualTo(reversal.credits());
        }

        @Test
        @DisplayName("La anulación es un asiento nuevo con la fuente (REVERSAL, id del anulado), su motivo y su autor")
        void theReversalIsANewEntryWithTheSourceOfTheReversedOne() {
            JournalEntry original = aManualEntry();

            JournalEntry reversal = original.reverse("Error al teclear el importe", "other-admin", LATER);

            assertThat(reversal.id()).isNotEqualTo(original.id());
            assertThat(reversal.source()).isEqualTo(new JournalSource(Kind.REVERSAL, original.id()));
            assertThat(reversal.customerAccount()).isEmpty();
            assertThat(reversal.reason()).contains("Error al teclear el importe");
            assertThat(reversal.postedBy()).contains("other-admin");
            assertThat(reversal.bookedAt()).isEqualTo(LATER);
        }

        @Test
        @DisplayName("El asiento original no cambia al anularlo")
        void theOriginalEntryIsNotChanged() {
            JournalEntry original = aManualEntry();
            List<JournalLine> linesBefore = original.lines();

            original.reverse("Error", "admin", LATER);

            assertThat(original.lines()).isEqualTo(linesBefore);
            assertThat(original.source().kind()).isEqualTo(Kind.MANUAL);
            assertThat(original.reason()).contains("Ajuste de la posición");
            assertThat(original.bookedAt()).isEqualTo(NOW);
        }

        @Test
        @DisplayName("Un asiento automático no se anula")
        void anAutomaticEntryCannotBeReversed() {
            JournalEntry deposit = balanced();

            assertThatExceptionOfType(EntryNotReversibleException.class)
                    .isThrownBy(() -> deposit.reverse("Error", "admin", LATER))
                    .satisfies(error -> {
                        assertThat(error.messageCode()).isEqualTo("error.journal-entry.not-manual");
                        assertThat(error.messageArguments()).containsExactly(deposit.id().toString());
                    });
        }

        @Test
        @DisplayName("Una anulación no se anula")
        void aReversalCannotBeReversed() {
            JournalEntry reversal = aManualEntry().reverse("Error", "admin", LATER);

            assertThatExceptionOfType(EntryNotReversibleException.class)
                    .isThrownBy(() -> reversal.reverse("Otra vez", "admin", LATER))
                    .satisfies(error -> assertThat(error.messageCode()).isEqualTo("error.journal-entry.not-manual"));
        }

        @ParameterizedTest
        @ValueSource(strings = {"", "  "})
        @DisplayName("Una anulación sin motivo se rechaza")
        void aReversalNeedsAReason(String reason) {
            JournalEntry original = aManualEntry();

            assertThatExceptionOfType(InvalidJournalEntryException.class)
                    .isThrownBy(() -> original.reverse(reason, "admin", LATER))
                    .satisfies(error -> assertThat(error.messageCode()).isEqualTo("error.journal-entry.reason"));
        }

        @Test
        @DisplayName("El motivo de la anulación tiene 500 caracteres como mucho")
        void theReasonOfTheReversalHasAtMostFiveHundredCharacters() {
            JournalEntry original = aManualEntry();

            assertThat(original.reverse("a".repeat(500), "admin", LATER).reason())
                    .hasValueSatisfying(reason -> assertThat(reason).hasSize(500));
            assertThatExceptionOfType(InvalidJournalEntryException.class)
                    .isThrownBy(() -> original.reverse("a".repeat(501), "admin", LATER));
        }

        @Test
        @DisplayName("Una anulación guardada se reconstituye con su fuente")
        void aStoredReversalIsReconstituted() {
            JournalEntry reversal = aManualEntry().reverse("Error", "admin", LATER);

            JournalEntry loaded = JournalEntry.reconstitute(reversal.id(), reversal.source(),
                    reversal.customerAccount(), reversal.bookedAt(), reversal.lines(), reversal.reason(),
                    reversal.postedBy());

            assertThat(loaded).isEqualTo(reversal);
            assertThat(loaded.source().kind()).isEqualTo(Kind.REVERSAL);
        }

        @Test
        @DisplayName("Una anulación no puede asentarse antes que el asiento que anula")
        void aReversalCannotBeBookedBeforeTheEntryItReverses() {
            JournalEntry original = aManualEntry();

            assertThatIllegalArgumentException()
                    .isThrownBy(() -> original.reverse("Error", "admin", original.bookedAt().minusSeconds(1)));
        }

        @Test
        @DisplayName("Una anulación guardada que dice anularse a sí misma no se reconstituye")
        void aStoredReversalThatReversesItselfIsNotReconstituted() {
            JournalEntry reversal = aManualEntry().reverse("Error", "admin", LATER);

            assertThatIllegalStateException().isThrownBy(() -> JournalEntry.reconstitute(reversal.id(),
                    new JournalSource(Kind.REVERSAL, reversal.id()), reversal.customerAccount(), reversal.bookedAt(),
                    reversal.lines(), reversal.reason(), reversal.postedBy()));
        }
    }

    @Nested
    @DisplayName("Identidad y reconstitución")
    class IdentityAndReconstitution {

        @Test
        @DisplayName("Dos asientos son iguales si tienen el mismo id")
        void twoEntriesAreEqualIfTheyShareTheId() {
            JournalEntry entry = balanced();

            JournalEntry same = JournalEntry.reconstitute(entry.id(), entry.source(), entry.customerAccount(),
                    entry.bookedAt(), entry.lines(), entry.reason(), entry.postedBy());

            assertThat(same).isEqualTo(entry).hasSameHashCodeAs(entry);
            assertThat(balanced()).isNotEqualTo(entry);
        }

        @Test
        @DisplayName("Un asiento guardado que no cuadra no se reconstituye")
        void aStoredEntryThatDoesNotBalanceIsNotReconstituted() {
            assertThatIllegalStateException().isThrownBy(() -> JournalEntry.reconstitute(UUID.randomUUID(), SOURCE,
                    Optional.of(ACCOUNT), NOW, List.of(
                            JournalLine.debit(LedgerAccount.CASH, MonetaryAmount.euros("50.00")),
                            JournalLine.credit(LedgerAccount.CUSTOMER_DEPOSITS, MonetaryAmount.euros("40.00"))),
                    Optional.empty(), Optional.empty()));
            assertThatIllegalStateException().isThrownBy(() -> JournalEntry.reconstitute(UUID.randomUUID(), SOURCE,
                    Optional.of(ACCOUNT), NOW, List.of(JournalLine.debit(LedgerAccount.CASH, MonetaryAmount.euros("50.00"))),
                    Optional.empty(), Optional.empty()));
        }

        @Test
        @DisplayName("La fuente exige la clase de suceso y su id")
        void theSourceRequiresTheKindAndTheId() {
            assertThatNullPointerException().isThrownBy(() -> new JournalSource(null, UUID.randomUUID()));
            assertThatNullPointerException().isThrownBy(() -> new JournalSource(Kind.DEPOSIT, null));
        }
    }

    @Nested
    @DisplayName("La forma del asiento sigue a su fuente")
    class Shape {

        @Test
        @DisplayName("Un ingreso con las cuentas cambiadas de lado se rechaza")
        void aDepositWithTheAccountsOnTheWrongSidesIsRejected() {
            assertThatIllegalArgumentException().isThrownBy(() -> JournalEntry.post(SOURCE, ACCOUNT, NOW, List.of(
                    JournalLine.debit(LedgerAccount.CUSTOMER_DEPOSITS, MonetaryAmount.euros("50.00")),
                    JournalLine.credit(LedgerAccount.CASH, MonetaryAmount.euros("50.00")))));
        }

        @Test
        @DisplayName("Un cambio de divisa sin importe en divisa en la posición se rechaza")
        void anExchangeWithoutTheForeignAmountOnThePositionIsRejected() {
            assertThatIllegalArgumentException().isThrownBy(() -> JournalEntry.post(EXCHANGE, ACCOUNT, NOW, List.of(
                    JournalLine.debit(LedgerAccount.FOREIGN_CURRENCY_POSITION, MonetaryAmount.euros("117.00")),
                    JournalLine.credit(LedgerAccount.CASH, MonetaryAmount.euros("117.00")))));
        }

        @Test
        @DisplayName("Un asiento guardado con la forma de otra fuente no se reconstituye")
        void aStoredEntryWithTheShapeOfAnotherSourceIsNotReconstituted() {
            JournalSource withdrawal = new JournalSource(Kind.WITHDRAWAL, UUID.randomUUID());
            assertThatIllegalStateException().isThrownBy(() -> JournalEntry.reconstitute(UUID.randomUUID(),
                    withdrawal, Optional.of(ACCOUNT), NOW, balanced().lines(), Optional.empty(), Optional.empty()));
        }
    }

    @Nested
    @DisplayName("La revalorización de la posición en divisa (R45)")
    class Revaluations {

        private final LocalDate day = LocalDate.of(2026, 12, 7);

        private Optional<JournalEntry> revalue(String rate, String bookedValue) {
            return JournalEntry.forRevaluation(new Revaluation(Currency.getInstance("GBP"), new BigDecimal(rate), day),
                    POUNDS, MonetaryAmount.euros(bookedValue), NOW);
        }

        @Test
        @DisplayName("100 libras asentadas a 117,00 € y revalorizadas a 1,19 dan una ganancia de 2,00 €: debe en la posición y haber en ganancias")
        void aGainDebitsThePositionAndCreditsTheUnrealizedGains() {
            JournalEntry entry = revalue("1.19", "117.00").orElseThrow();

            assertThat(entry.lines()).containsExactly(
                    JournalLine.debit(LedgerAccount.FOREIGN_CURRENCY_POSITION, MonetaryAmount.euros("2.00")),
                    JournalLine.credit(LedgerAccount.UNREALIZED_FX_GAINS, MonetaryAmount.euros("2.00")));
            assertThat(entry.debits()).isEqualTo(entry.credits());
        }

        @Test
        @DisplayName("Revalorizadas a 1,15 dan una pérdida de 2,00 €: debe en pérdidas y haber en la posición")
        void aLossDebitsTheUnrealizedLossesAndCreditsThePosition() {
            JournalEntry entry = revalue("1.15", "117.00").orElseThrow();

            assertThat(entry.lines()).containsExactly(
                    JournalLine.debit(LedgerAccount.UNREALIZED_FX_LOSSES, MonetaryAmount.euros("2.00")),
                    JournalLine.credit(LedgerAccount.FOREIGN_CURRENCY_POSITION, MonetaryAmount.euros("2.00")));
        }

        @Test
        @DisplayName("Sin saldo en divisa o sin fecha no hay revalorización")
        void theForeignBalanceAndTheInstantAreRequired() {
            Revaluation revaluation = new Revaluation(Currency.getInstance("GBP"), new BigDecimal("1.19"), day);
            MonetaryAmount booked = MonetaryAmount.euros("117.00");

            assertThatNullPointerException().isThrownBy(() -> JournalEntry.forRevaluation(revaluation, null, booked, NOW))
                    .withMessageContaining("saldo en divisa");
            assertThatNullPointerException().isThrownBy(() -> JournalEntry.forRevaluation(revaluation, POUNDS, booked, null))
                    .withMessageContaining("fecha");
        }

        @Test
        @DisplayName("Al mismo tipo con el que están asentadas no hay diferencia y no hay asiento")
        void withoutDifferenceThereIsNoEntry() {
            assertThat(revalue("1.17", "117.00")).isEmpty();
        }

        @Test
        @DisplayName("El valor objetivo se redondea a céntimos (R12) antes de restar el valor asentado")
        void theTargetValueIsRoundedToCents() {
            // 100 GBP x 1,17004 = 117,004 -> 117,00: sin diferencia
            assertThat(revalue("1.17004", "117.00")).isEmpty();
            // 100 GBP x 1,17005 = 117,005 -> 117,01: ganancia de 0,01
            assertThat(revalue("1.17005", "117.00").orElseThrow().debits()).isEqualTo(MonetaryAmount.euros("0.01"));
        }

        @Test
        @DisplayName("El asiento es un asiento del banco: sin cuenta de cliente, motivo ni autor, con su fuente por divisa y fecha y sin importe en divisa")
        void theEntryHasItsOwnShape() {
            Revaluation revaluation = new Revaluation(Currency.getInstance("GBP"), new BigDecimal("1.19"), day);

            JournalEntry entry = revalue("1.19", "117.00").orElseThrow();

            assertThat(entry.source()).isEqualTo(revaluation.source());
            assertThat(entry.revaluation()).contains(revaluation);
            assertThat(entry.customerAccount()).isEmpty();
            assertThat(entry.reason()).isEmpty();
            assertThat(entry.postedBy()).isEmpty();
            assertThat(entry.bookedAt()).isEqualTo(NOW);
            assertThat(entry.lines()).allSatisfy(line -> assertThat(line.foreignAmount()).isEmpty());
        }

        @Test
        @DisplayName("El saldo en divisa debe estar en la divisa revalorizada y el valor asentado, en euros")
        void theBalanceAndTheBookedValueMustBeInTheirCurrencies() {
            Revaluation revaluation = new Revaluation(Currency.getInstance("GBP"), new BigDecimal("1.19"), day);

            assertThatExceptionOfType(CurrencyMismatchException.class).isThrownBy(() -> JournalEntry.forRevaluation(
                    revaluation, MonetaryAmount.euros("100.00"), MonetaryAmount.euros("117.00"), NOW));
            assertThatExceptionOfType(CurrencyMismatchException.class).isThrownBy(() -> JournalEntry.forRevaluation(
                    revaluation, POUNDS, POUNDS, NOW));
        }

        @Test
        @DisplayName("Un asiento de revalorización guardado se reconstituye con su revalorización")
        void aStoredRevaluationIsReconstituted() {
            JournalEntry entry = revalue("1.19", "117.00").orElseThrow();

            JournalEntry same = JournalEntry.reconstitute(entry.id(), entry.source(), entry.customerAccount(),
                    entry.bookedAt(), entry.lines(), entry.reason(), entry.postedBy(), entry.revaluation());

            assertThat(same).isEqualTo(entry);
            assertThat(same.revaluation()).isEqualTo(entry.revaluation());
        }

        @Test
        @DisplayName("Un asiento de revalorización guardado sin su revalorización, con otra fuente o con una forma ajena no se reconstituye")
        void aStoredRevaluationWithAnIncoherentShapeIsNotReconstituted() {
            JournalEntry entry = revalue("1.19", "117.00").orElseThrow();
            Revaluation other = new Revaluation(Currency.getInstance("GBP"), new BigDecimal("1.19"), day.plusDays(1));

            assertThatIllegalStateException().isThrownBy(() -> JournalEntry.reconstitute(entry.id(), entry.source(),
                    entry.customerAccount(), NOW, entry.lines(), Optional.empty(), Optional.empty(), Optional.empty()));
            assertThatIllegalStateException().isThrownBy(() -> JournalEntry.reconstitute(entry.id(), entry.source(),
                    entry.customerAccount(), NOW, entry.lines(), Optional.empty(), Optional.empty(), Optional.of(other)));
            assertThatIllegalStateException().isThrownBy(() -> JournalEntry.reconstitute(entry.id(), entry.source(),
                    Optional.of(ACCOUNT), NOW, entry.lines(), Optional.empty(), Optional.empty(), entry.revaluation()));
            assertThatIllegalStateException().isThrownBy(() -> JournalEntry.reconstitute(entry.id(), entry.source(),
                    entry.customerAccount(), NOW, List.of(
                            JournalLine.debit(LedgerAccount.CASH, MonetaryAmount.euros("2.00")),
                            JournalLine.credit(LedgerAccount.UNREALIZED_FX_GAINS, MonetaryAmount.euros("2.00"))),
                    Optional.empty(), Optional.empty(), entry.revaluation()));
            assertThatIllegalStateException().isThrownBy(() -> JournalEntry.reconstitute(entry.id(), entry.source(),
                    entry.customerAccount(), NOW, List.of(
                            JournalLine.debit(LedgerAccount.FOREIGN_CURRENCY_POSITION, MonetaryAmount.euros("2.00"), POUNDS),
                            JournalLine.credit(LedgerAccount.UNREALIZED_FX_GAINS, MonetaryAmount.euros("2.00"))),
                    Optional.empty(), Optional.empty(), entry.revaluation()));
        }

        @Test
        @DisplayName("Un asiento que no es de revalorización no admite una revalorización")
        void anEntryThatIsNotARevaluationDoesNotAcceptOne() {
            Revaluation revaluation = new Revaluation(Currency.getInstance("GBP"), new BigDecimal("1.19"), day);
            JournalEntry deposit = balanced();

            assertThatIllegalStateException().isThrownBy(() -> JournalEntry.reconstitute(deposit.id(),
                    deposit.source(), deposit.customerAccount(), NOW, deposit.lines(), Optional.empty(),
                    Optional.empty(), Optional.of(revaluation)));
        }

        @Test
        @DisplayName("Un asiento manual no lleva revalorización")
        void aManualEntryHasNoRevaluation() {
            assertThat(JournalEntry.postManual(List.of(
                    JournalLine.debit(LedgerAccount.CASH, MonetaryAmount.euros("5.00")),
                    JournalLine.credit(LedgerAccount.BANK_EQUITY, MonetaryAmount.euros("5.00"))), "ajuste", "admin", NOW)
                    .revaluation()).isEmpty();
        }
    }
}
