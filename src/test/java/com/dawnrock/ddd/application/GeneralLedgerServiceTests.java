package com.dawnrock.ddd.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Currency;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.dawnrock.ddd.adapter.out.persistence.PersistenceTestAdapters;
import com.dawnrock.ddd.domain.model.CheckingAccountRepository;
import com.dawnrock.ddd.domain.model.CurrencyExchanged;
import com.dawnrock.ddd.domain.model.JournalEntry;
import com.dawnrock.ddd.domain.model.JournalEntryRepository;
import com.dawnrock.ddd.domain.model.MonetaryAmount;
import com.dawnrock.ddd.domain.model.MoneyDeposited;
import com.dawnrock.ddd.domain.model.MoneyWithdrawn;
import com.dawnrock.ddd.domain.model.Revaluation;
import com.dawnrock.ddd.support.TestAccounts;

class GeneralLedgerServiceTests {

    private static final Instant NOW = Instant.parse("2026-12-06T10:00:00Z");
    private static final Caller ADMIN = Caller.administrator("admin");

    private JournalEntryRepository journal;
    private CheckingAccountRepository accounts;
    private GeneralLedgerService service;

    @BeforeEach
    void setUp() {
        journal = PersistenceTestAdapters.journal();
        accounts = PersistenceTestAdapters.accounts();
        service = newService(journal);
    }

    private GeneralLedgerService newService(JournalEntryRepository repository) {
        return new GeneralLedgerService(repository, accounts, PersistenceTestAdapters.unitOfWork(),
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static CurrencyExchanged hundredPounds(UUID account) {
        return new CurrencyExchanged(account, UUID.randomUUID(),
                new MonetaryAmount(new BigDecimal("100.00"), Currency.getInstance("GBP")), new BigDecimal("1.17"),
                new BigDecimal("1.16415000"), MonetaryAmount.euros("117.00"), MonetaryAmount.euros("116.42"),
                MonetaryAmount.euros("0.58"), NOW);
    }

    @Test
    @DisplayName("Asentar dos veces el mismo ingreso guarda un solo asiento")
    void bookingTheSameDepositTwiceSavesOneEntry() {
        MoneyDeposited event = new MoneyDeposited(UUID.randomUUID(), UUID.randomUUID(),
                MonetaryAmount.euros("50.00"), NOW);

        service.book(event);
        service.book(event);

        assertThat(journal.findAll()).hasSize(1);
    }

    @Test
    @DisplayName("Asentar dos veces la misma retirada o el mismo cambio guarda un solo asiento de cada")
    void bookingTheSameWithdrawalAndExchangeTwiceSavesOneEntryOfEach() {
        MoneyWithdrawn withdrawal = new MoneyWithdrawn(UUID.randomUUID(), UUID.randomUUID(),
                MonetaryAmount.euros("20.00"), NOW);
        CurrencyExchanged exchange = hundredPounds(UUID.randomUUID());

        service.book(withdrawal);
        service.book(withdrawal);
        service.book(exchange);
        service.book(exchange);

        assertThat(journal.findAll()).hasSize(2);
    }

    @Test
    @DisplayName("Un cliente no puede consultar el libro mayor (R41)")
    void aCustomerCannotViewTheGeneralLedger() {
        assertThatExceptionOfType(ForbiddenOperationException.class)
                .isThrownBy(() -> service.summary(Caller.customer("ada")))
                .satisfies(error -> assertThat(error.messageCode()).isEqualTo("error.forbidden.general-ledger"));
    }

    @Test
    @DisplayName("Sin asientos el administrador ve un libro vacío con todo a cero")
    void withoutEntriesTheAdministratorSeesAnEmptyLedger() {
        GeneralLedgerSummary summary = service.summary(ADMIN);

        assertThat(summary.ledgerCurrency()).isEqualTo("EUR");
        assertThat(summary.currencies()).isEmpty();
        assertThat(summary.total().entries()).isZero();
        assertThat(summary.total().debits()).isEqualByComparingTo("0");
        assertThat(summary.total().reconciled()).isTrue();
    }

    @Test
    @DisplayName("El administrador ve las filas por divisa, los totales del libro y los saldos de las cuentas")
    void theAdministratorGetsTheTotals() {
        var ada = TestAccounts.anAccount().initialDeposit("116.42").open();
        accounts.save(ada);
        service.book(new MoneyDeposited(ada.id(), UUID.randomUUID(), MonetaryAmount.euros("116.42"), NOW));
        service.book(hundredPounds(ada.id()));

        GeneralLedgerSummary summary = service.summary(ADMIN);

        assertThat(summary.currencies()).extracting(CurrencyLedgerTotals::currency).containsExactly("EUR", "GBP");
        CurrencyLedgerTotals euro = summary.currencies().get(0);
        assertThat(euro.amountIn()).isEqualByComparingTo("116.42");
        assertThat(euro.amountOut()).isEqualByComparingTo("0.00");
        assertThat(euro.ledgerValue()).isEqualByComparingTo("116.42");
        assertThat(euro.operations()).isEqualTo(1);
        CurrencyLedgerTotals pounds = summary.currencies().get(1);
        assertThat(pounds.amountIn()).isEqualByComparingTo("100.00");
        assertThat(pounds.ledgerValue()).isEqualByComparingTo("117.00");
        assertThat(pounds.marginEarned()).isEqualByComparingTo("0.58");
        assertThat(pounds.operations()).isEqualTo(1);
        LedgerTotals total = summary.total();
        assertThat(total.entries()).isEqualTo(2);
        assertThat(total.debits()).isEqualByComparingTo("233.42");
        assertThat(total.credits()).isEqualByComparingTo("233.42");
        assertThat(total.cash()).isEqualByComparingTo("0.00");
        assertThat(total.foreignCurrencyPosition()).isEqualByComparingTo("117.00");
        assertThat(total.customerDeposits()).isEqualByComparingTo("116.42");
        assertThat(total.fxIncome()).isEqualByComparingTo("0.58");
        assertThat(total.accountBalances()).isEqualByComparingTo("116.42");
        assertThat(total.reconciled()).isTrue();
    }

    @Test
    @DisplayName("Si un movimiento aún espera en el outbox, los depósitos de clientes y los saldos no concilian")
    void aPendingMovementLeavesTheLedgerUnreconciled() {
        accounts.save(TestAccounts.anAccount().initialDeposit("100.00").open());

        assertThat(service.summary(ADMIN).total().reconciled()).isFalse();
    }

    @Test
    @DisplayName("El resumen enseña la revalorización acumulada, el último tipo y las cuentas de ganancias y pérdidas, y sigue conciliado")
    void theSummaryShowsTheAccumulatedRevaluationAndStaysReconciled() {
        var ada = TestAccounts.anAccount().initialDeposit("116.42").open();
        accounts.save(ada);
        service.book(new MoneyDeposited(ada.id(), UUID.randomUUID(), MonetaryAmount.euros("116.42"), NOW));
        service.book(hundredPounds(ada.id()));
        Currency pound = Currency.getInstance("GBP");
        MonetaryAmount hundred = new MonetaryAmount(new BigDecimal("100.00"), pound);
        LocalDate today = LocalDate.of(2026, 12, 7);
        journal.save(JournalEntry.forRevaluation(new Revaluation(pound, new BigDecimal("1.19"), today), hundred,
                MonetaryAmount.euros("117.00"), NOW).orElseThrow());
        journal.save(JournalEntry.forRevaluation(new Revaluation(pound, new BigDecimal("1.16"), today.plusDays(1)),
                hundred, MonetaryAmount.euros("119.00"), NOW).orElseThrow());

        GeneralLedgerSummary summary = service.summary(ADMIN);

        CurrencyLedgerTotals pounds = summary.currencies().get(1);
        assertThat(pounds.ledgerValue()).isEqualByComparingTo("116.00");
        assertThat(pounds.revaluation()).isEqualByComparingTo("-1.00");
        assertThat(pounds.lastRevaluationRate()).hasValueSatisfying(rate -> assertThat(rate).isEqualByComparingTo("1.16"));
        assertThat(pounds.lastRevaluationRate().orElseThrow().toPlainString()).isEqualTo("1.16");
        assertThat(pounds.lastRevaluationDate()).contains(today.plusDays(1));
        assertThat(pounds.operations()).isEqualTo(3);
        CurrencyLedgerTotals euro = summary.currencies().get(0);
        assertThat(euro.revaluation()).isEqualByComparingTo("0");
        assertThat(euro.lastRevaluationRate()).isEmpty();
        LedgerTotals total = summary.total();
        assertThat(total.foreignCurrencyPosition()).isEqualByComparingTo("116.00");
        assertThat(total.unrealizedFxGains()).isEqualByComparingTo("2.00");
        assertThat(total.unrealizedFxLosses()).isEqualByComparingTo("3.00");
        assertThat(total.debits()).isEqualByComparingTo(total.credits());
        assertThat(total.entries()).isEqualTo(4);
        assertThat(summary.currencies().stream().mapToLong(CurrencyLedgerTotals::operations).sum())
                .isEqualTo(total.entries());
        assertThat(total.reconciled()).isTrue();
    }
}
