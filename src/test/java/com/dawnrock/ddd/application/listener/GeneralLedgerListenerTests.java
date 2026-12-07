package com.dawnrock.ddd.application.listener;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.Currency;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.dawnrock.ddd.adapter.out.persistence.PersistenceTestAdapters;
import com.dawnrock.ddd.application.GeneralLedgerService;
import com.dawnrock.ddd.domain.model.CurrencyExchanged;
import com.dawnrock.ddd.domain.model.JournalEntryRepository;
import com.dawnrock.ddd.domain.model.JournalSource.Kind;
import com.dawnrock.ddd.domain.model.MonetaryAmount;
import com.dawnrock.ddd.domain.model.MoneyDeposited;
import com.dawnrock.ddd.domain.model.MoneyWithdrawn;

class GeneralLedgerListenerTests {

    private static final Instant NOW = Instant.parse("2026-12-06T10:00:00Z");

    private JournalEntryRepository journal;
    private GeneralLedgerListener listener;

    @BeforeEach
    void setUp() {
        journal = PersistenceTestAdapters.journal();
        listener = new GeneralLedgerListener(new GeneralLedgerService(journal, PersistenceTestAdapters.accounts(),
                PersistenceTestAdapters.unitOfWork(), Clock.systemUTC()));
    }

    @Test
    @DisplayName("Asienta cada ingreso, retirada y cambio de divisa que le entrega el outbox")
    void itBooksEveryDepositWithdrawalAndExchangeItReceives() {
        UUID account = UUID.randomUUID();

        listener.on(new MoneyDeposited(account, UUID.randomUUID(), MonetaryAmount.euros("50.00"), NOW));
        listener.on(new MoneyWithdrawn(account, UUID.randomUUID(), MonetaryAmount.euros("20.00"), NOW));
        listener.on(new CurrencyExchanged(account, UUID.randomUUID(),
                new MonetaryAmount(new BigDecimal("100.00"), Currency.getInstance("GBP")), new BigDecimal("1.17"),
                new BigDecimal("1.16415000"), MonetaryAmount.euros("117.00"), MonetaryAmount.euros("116.42"),
                MonetaryAmount.euros("0.58"), NOW));

        assertThat(journal.findAll()).extracting(entry -> entry.source().kind())
                .containsExactlyInAnyOrder(Kind.DEPOSIT, Kind.WITHDRAWAL, Kind.CURRENCY_EXCHANGE);
    }

    @Test
    @DisplayName("Un evento entregado dos veces se asienta una sola vez")
    void anEventDeliveredTwiceIsBookedOnce() {
        MoneyDeposited deposit = new MoneyDeposited(UUID.randomUUID(), UUID.randomUUID(),
                MonetaryAmount.euros("50.00"), NOW);

        listener.on(deposit);
        listener.on(deposit);

        assertThat(journal.findAll()).hasSize(1);
    }
}
