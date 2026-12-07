package com.dawnrock.ddd.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;

import com.dawnrock.ddd.domain.model.GeneralLedgerReport;
import com.dawnrock.ddd.domain.model.JournalEntry;
import com.dawnrock.ddd.domain.model.JournalEntryRepository;
import com.dawnrock.ddd.domain.model.JournalSource;
import com.dawnrock.ddd.domain.model.LedgerAccount;
import com.dawnrock.ddd.domain.model.MonetaryAmount;

/**
 * La reconstrucción de V5 (#259): se migra a V4 con el {@code target} de Flyway, se insertan cuentas, movimientos y
 * cotizaciones, se migra a V5 y se releen los asientos por el repositorio (que comprueba R38 al reconstituir). Base H2
 * propia en modo PostgreSQL, con el mismo SQL que en Neon.
 */
class GeneralLedgerBackfillMigrationTests {

    private static final OffsetDateTime WHEN = OffsetDateTime.parse("2026-12-01T10:00:00Z");

    private ConfigurableApplicationContext context;
    private JdbcTemplate jdbc;
    private JournalEntryRepository journal;

    private final UUID ada = UUID.randomUUID();
    private final UUID grace = UUID.randomUUID();
    private final UUID exchangedQuote = UUID.randomUUID();
    private final UUID zeroMarginQuote = UUID.randomUUID();
    private final UUID unusedQuote = UUID.randomUUID();
    private final UUID rejectedWithdrawal = UUID.randomUUID();

    @BeforeEach
    void migrateToV4AndInsertTheHistory() {
        context = new SpringApplicationBuilder(JpaTestDatabase.Config.class)
                .web(WebApplicationType.NONE)
                .logStartupInfo(false)
                .run("--spring.datasource.url=jdbc:h2:mem:backfill-" + UUID.randomUUID()
                                + ";MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH;DB_CLOSE_DELAY=-1",
                        "--spring.flyway.target=4",
                        "--spring.jpa.hibernate.ddl-auto=none");
        jdbc = context.getBean(JdbcTemplate.class);
        journal = new JpaJournalEntryRepository(context.getBean(JournalEntryJpaRepository.class));

        account(ada, "ES8099990001450000000001", "216.42");
        account(grace, "ES8099990001450000000002", "32.00");
        transaction(ada, 0, "DEPOSIT", "100.00", null, "APPROVED");
        transaction(ada, 1, "DEPOSIT", "50.00", null, "APPROVED");
        transaction(ada, 2, "WITHDRAWAL", "30.00", null, "APPROVED");
        jdbc.update("insert into account_transaction (id, account_id, position, type, amount, currency, occurred_on,"
                + " counterpart, status, original_amount, original_currency, exchange_rate)"
                + " values (?, ?, 3, 'DEPOSIT', 116.42, 'EUR', ?, null, 'APPROVED', 100.00, 'GBP', 1.16415000)",
                UUID.randomUUID(), ada, WHEN);
        transaction(ada, 4, "WITHDRAWAL", "20.00", "ES8099990001450000000002", "APPROVED");
        jdbc.update("insert into account_transaction (id, account_id, position, type, amount, currency, occurred_on,"
                + " counterpart, status) values (?, ?, 5, 'WITHDRAWAL', 500.00, 'EUR', ?, null, 'REJECTED')",
                rejectedWithdrawal, ada, WHEN);
        transaction(grace, 0, "DEPOSIT", "20.00", "ES8099990001450000000001", "APPROVED");
        transaction(grace, 1, "DEPOSIT", "12.00", null, "APPROVED");
        quote(exchangedQuote, ada, "100.00", "GBP", "1.17", "0.005", "1.16415000", "116.42", true);
        quote(zeroMarginQuote, grace, "10.00", "GBP", "1.2", "0", "1.20000000", "12.00", true);
        quote(unusedQuote, ada, "100.00", "USD", "0.86", "0.005", "0.85570000", "85.57", false);
    }

    @AfterEach
    void closeTheDatabase() {
        context.close();
    }

    private void migrateToV5() {
        Flyway.configure().dataSource(jdbc.getDataSource()).load().migrate();
    }

    private void account(UUID id, String number, String balance) {
        jdbc.update("insert into checking_account (id, account_number, holder_id, holder_tax_id, holder_full_name,"
                + " holder_segment, balance, currency, version) values (?, ?, ?, '12345678Z', 'Titular', 'RETAIL',"
                + " ?, 'EUR', 0)", id, number, UUID.randomUUID(), new BigDecimal(balance));
    }

    private void transaction(UUID account, int position, String type, String amount, String counterpart,
                             String status) {
        jdbc.update("insert into account_transaction (id, account_id, position, type, amount, currency, occurred_on,"
                + " counterpart, status) values (?, ?, ?, ?, ?, 'EUR', ?, ?, ?)", UUID.randomUUID(), account,
                position, type, new BigDecimal(amount), WHEN, counterpart, status);
    }

    private void quote(UUID id, UUID account, String original, String currency, String marketRate, String margin,
                       String appliedRate, String converted, boolean redeemed) {
        jdbc.update("insert into currency_quote (id, account_id, original_amount, original_currency, market_rate,"
                + " rate_date, margin, applied_rate, converted_amount, converted_currency, quoted_at, expires_at,"
                + " redeemed, version) values (?, ?, ?, ?, ?, '2026-11-30', ?, ?, ?, 'EUR', ?, ?, ?, 0)", id, account,
                new BigDecimal(original), currency, new BigDecimal(marketRate), new BigDecimal(margin),
                new BigDecimal(appliedRate), new BigDecimal(converted), WHEN, WHEN.plusSeconds(30), redeemed);
    }

    @Test
    @DisplayName("V5 asienta cada movimiento aprobado y cada cotización canjeada, y ninguna retirada rechazada ni cotización sin canjear")
    void v5BooksEveryApprovedMovementAndEveryRedeemedQuote() {
        migrateToV5();

        List<JournalEntry> entries = journal.findAll();

        assertThat(entries).hasSize(9);
        assertThat(entries).allSatisfy(entry -> assertThat(entry.debits()).isEqualTo(entry.credits()));
        assertThat(entries).extracting(entry -> entry.source().kind().name()).containsOnly(
                "DEPOSIT", "WITHDRAWAL", "CURRENCY_EXCHANGE");
        assertThat(journal.existsFor(new JournalSource(JournalSource.Kind.WITHDRAWAL, rejectedWithdrawal))).isFalse();
        assertThat(journal.existsFor(new JournalSource(JournalSource.Kind.CURRENCY_EXCHANGE, unusedQuote))).isFalse();
        assertThat(journal.existsFor(new JournalSource(JournalSource.Kind.CURRENCY_EXCHANGE, exchangedQuote))).isTrue();
    }

    @Test
    @DisplayName("El asiento del cambio de ejemplo debita 117,00 con las 100 GBP y acredita 116,42 en caja y 0,58 de margen")
    void theBackfilledExchangeHasTheMarginOfTheExample() {
        migrateToV5();

        JournalEntry exchange = journal.findAll().stream()
                .filter(entry -> entry.source().id().equals(exchangedQuote)).findFirst().orElseThrow();

        assertThat(exchange.customerAccount()).contains(ada);
        assertThat(exchange.lines()).extracting(line -> line.account(), line -> line.side().name(),
                line -> line.amount()).containsExactly(
                        org.assertj.core.groups.Tuple.tuple(LedgerAccount.FOREIGN_CURRENCY_POSITION, "DEBIT",
                                MonetaryAmount.euros("117.00")),
                        org.assertj.core.groups.Tuple.tuple(LedgerAccount.CASH, "CREDIT",
                                MonetaryAmount.euros("116.42")),
                        org.assertj.core.groups.Tuple.tuple(LedgerAccount.FX_INCOME, "CREDIT",
                                MonetaryAmount.euros("0.58")));
        assertThat(exchange.lines().get(0).foreignAmount()).hasValueSatisfying(
                foreign -> assertThat(foreign.toString()).isEqualTo("100.00 GBP"));
    }

    @Test
    @DisplayName("Un cambio sin margen se reconstruye con dos líneas, sin ingreso")
    void anExchangeWithoutMarginIsBackfilledWithTwoLines() {
        migrateToV5();

        JournalEntry exchange = journal.findAll().stream()
                .filter(entry -> entry.source().id().equals(zeroMarginQuote)).findFirst().orElseThrow();

        assertThat(exchange.lines()).extracting(line -> line.account()).containsExactly(
                LedgerAccount.FOREIGN_CURRENCY_POSITION, LedgerAccount.CASH);
    }

    @Test
    @DisplayName("Tras V5 los depósitos de clientes igualan la suma de los saldos de las cuentas (R42)")
    void afterV5CustomerDepositsEqualTheSumOfTheAccountBalances() {
        migrateToV5();

        GeneralLedgerReport report = GeneralLedgerReport.of(journal.findAll());
        BigDecimal balances = jdbc.queryForObject("select sum(balance) from checking_account", BigDecimal.class);

        assertThat(report.balance(LedgerAccount.CUSTOMER_DEPOSITS).amount()).isEqualByComparingTo(balances);
        assertThat(report.debits()).isEqualTo(report.credits());
        assertThat(report.balance(LedgerAccount.FX_INCOME)).isEqualTo(MonetaryAmount.euros("0.58"));
    }
}
