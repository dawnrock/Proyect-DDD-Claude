package com.dawnrock.ddd;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import com.dawnrock.ddd.adapter.out.event.OutboxRelay;
import com.dawnrock.ddd.application.AccountOpeningCommands;
import com.dawnrock.ddd.application.AccountSummary;
import com.dawnrock.ddd.application.Caller;
import com.dawnrock.ddd.application.ConvertedDepositCommand;
import com.dawnrock.ddd.application.CurrencyQuoteSummary;
import com.dawnrock.ddd.application.DepositCommand;
import com.dawnrock.ddd.application.ForeignCurrencyDepositCommands;
import com.dawnrock.ddd.application.GeneralLedgerQueries;
import com.dawnrock.ddd.application.MoneyMovementCommands;
import com.dawnrock.ddd.application.OpenAccountCommand;
import com.dawnrock.ddd.application.QuoteDepositCommand;
import com.dawnrock.ddd.application.TransferCommand;
import com.dawnrock.ddd.application.WithdrawCommand;
import com.dawnrock.ddd.domain.model.GeneralLedgerReport;
import com.dawnrock.ddd.domain.model.JournalEntry;
import com.dawnrock.ddd.domain.model.JournalEntryRepository;
import com.dawnrock.ddd.domain.model.JournalSource;
import com.dawnrock.ddd.domain.model.LedgerAccount;
import com.dawnrock.ddd.domain.model.MonetaryAmount;

/**
 * El libro mayor de extremo a extremo por el outbox (#259, ADR 0033): los movimientos de dinero guardan sus eventos, el
 * relé los entrega y el libro los asienta, uno por movimiento y cuadrado (R38, R42). Con el proveedor de tipos simulado
 * (GBP a EUR a 1,17, margen del 0,5 %). La base se comparte con otros tests, así que se comprueban solo los asientos
 * de las cuentas de este.
 */
@SpringBootTest(properties = "app.events.outbox.relay-interval=1h")
class GeneralLedgerIntegrationTests {

    private static final Caller ADMIN = Caller.administrator("admin");

    @Autowired
    private AccountOpeningCommands opening;

    @Autowired
    private MoneyMovementCommands movements;

    @Autowired
    private ForeignCurrencyDepositCommands foreignDeposits;

    @Autowired
    private GeneralLedgerQueries ledger;

    @Autowired
    private JournalEntryRepository journal;

    @Autowired
    private OutboxRelay relay;

    @Autowired
    private JdbcTemplate jdbc;

    private AccountSummary open(String name, String taxId, String username) {
        return opening.openAccount(ADMIN, OpenAccountCommand.of(name, taxId, username + "@example.com",
                new BigDecimal("100"), username));
    }

    /** Entrega los eventos pendientes de esas cuentas (otros tests pueden haber dejado más delante en la cola). */
    private void relayEventsOf(Set<UUID> accounts) {
        for (int pass = 0; pass < 50 && pending(accounts) > 0; pass++) {
            relay.relayPending();
        }
        assertThat(pending(accounts)).isZero();
    }

    private int pending(Set<UUID> accounts) {
        return accounts.stream().mapToInt(account -> jdbc.queryForObject(
                "select count(*) from domain_event_outbox where account_id = ? and published_at is null"
                        + " and failed_at is null", Integer.class, account)).sum();
    }

    private List<JournalEntry> entriesOf(Set<UUID> accounts) {
        return journal.findAll().stream()
                .filter(entry -> entry.customerAccount().filter(accounts::contains).isPresent())
                .toList();
    }

    @Test
    @DisplayName("Cada movimiento queda en un asiento cuadrado, el rechazado en ninguno, y los depósitos de clientes igualan los saldos (R42)")
    void everyMovementIsBookedOnceAndCustomerDepositsEqualTheBalances() {
        AccountSummary ada = open("Ada Lovelace", "23232323T", "ledger-ada");
        AccountSummary grace = open("Grace Hopper", "34343434H", "ledger-grace");
        Set<UUID> mine = Set.of(ada.id(), grace.id());
        movements.deposit(ADMIN, DepositCommand.of(ada.id(), new BigDecimal("50")));
        movements.withdraw(ADMIN, WithdrawCommand.of(ada.id(), new BigDecimal("30")));
        String rejected = movements.withdraw(ADMIN, WithdrawCommand.of(ada.id(), new BigDecimal("100000"))).status();
        movements.transfer(ADMIN, TransferCommand.of(ada.id(), grace.accountNumber(), new BigDecimal("20")));
        CurrencyQuoteSummary quote = foreignDeposits.quote(ADMIN,
                new QuoteDepositCommand(ada.id(), new BigDecimal("100"), "GBP"));
        foreignDeposits.deposit(ADMIN, new ConvertedDepositCommand(ada.id(), quote.id()));

        relayEventsOf(mine);

        assertThat(rejected).isEqualTo("REJECTED");
        List<JournalEntry> entries = entriesOf(mine);
        // 2 aperturas, 1 ingreso, 1 retirada, 2 de la transferencia, 1 cambio y su ingreso; la retirada rechazada, ninguno
        assertThat(entries).hasSize(8);
        assertThat(entries).allSatisfy(entry -> assertThat(entry.debits()).isEqualTo(entry.credits()));
        assertThat(entries).extracting(entry -> entry.source()).doesNotHaveDuplicates();
        JournalEntry exchange = entries.stream()
                .filter(entry -> entry.source().kind() == JournalSource.Kind.CURRENCY_EXCHANGE)
                .findFirst().orElseThrow();
        assertThat(exchange.source().id()).isEqualTo(quote.id());
        assertThat(exchange.debits()).isEqualTo(MonetaryAmount.euros("117.00"));
        BigDecimal balances = jdbc.queryForObject("select sum(balance) from checking_account where id in (?, ?)",
                BigDecimal.class, ada.id(), grace.id());
        GeneralLedgerReport report = GeneralLedgerReport.of(entries);
        assertThat(report.balance(LedgerAccount.CUSTOMER_DEPOSITS).amount()).isEqualByComparingTo(balances);
        // Entran 200 € (aperturas) y 50 € y salen 30 €; el cambio y la transferencia no mueven la caja
        assertThat(report.balance(LedgerAccount.CASH)).isEqualTo(MonetaryAmount.euros("220.00"));
        assertThat(report.balance(LedgerAccount.FX_INCOME)).isEqualTo(MonetaryAmount.euros("0.58"));
        assertThat(ledger.summary(ADMIN).currencies()).extracting(row -> row.currency()).contains("EUR", "GBP");
    }

    @Test
    @DisplayName("Un evento entregado otra vez (la fila vuelve a pendiente) no asienta nada más")
    void anEventDeliveredAgainBooksNothingMore() {
        AccountSummary alan = open("Alan Turing", "45454545J", "ledger-alan");
        Set<UUID> mine = Set.of(alan.id());
        relayEventsOf(mine);
        assertThat(entriesOf(mine)).hasSize(1);

        jdbc.update("update domain_event_outbox set published_at = null, attempts = 0 where account_id = ?",
                alan.id());
        relayEventsOf(mine);

        assertThat(entriesOf(mine)).hasSize(1);
    }
}
