package com.dawnrock.ddd.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Currency;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Contrato del puerto {@link JournalEntryRepository}: lo que cumple cualquier implementación. Cada adaptador lo hereda
 * con un test que crea un repositorio vacío. Compara por contenido, no por referencia.
 */
public abstract class JournalEntryRepositoryContract {

    protected static final UUID ACCOUNT = UUID.randomUUID();
    protected static final Instant NOW = Instant.parse("2026-12-06T10:00:00Z");

    protected JournalEntryRepository repository;

    /** Un repositorio vacío, nuevo en cada test. */
    protected abstract JournalEntryRepository createRepository();

    @BeforeEach
    void createEmptyRepository() {
        repository = createRepository();
    }

    protected static JournalEntry aDeposit(String amount, Instant when) {
        return JournalEntry.forDeposit(
                new MoneyDeposited(ACCOUNT, UUID.randomUUID(), MonetaryAmount.euros(amount), when));
    }

    protected static JournalEntry anExchange() {
        return JournalEntry.forCurrencyExchange(new CurrencyExchanged(ACCOUNT, UUID.randomUUID(),
                new MonetaryAmount(new BigDecimal("100.00"), Currency.getInstance("GBP")), new BigDecimal("1.17"),
                new BigDecimal("1.16415000"), MonetaryAmount.euros("117.00"), MonetaryAmount.euros("116.42"),
                MonetaryAmount.euros("0.58"), NOW));
    }

    @Test
    @DisplayName("Un asiento guardado se recupera con sus líneas en orden y el importe en divisa de la posición")
    void aSavedEntryIsFoundWithItsLinesInOrder() {
        JournalEntry exchange = anExchange();

        repository.save(exchange);

        JournalEntry found = repository.findAll().get(0);
        assertThat(found).isEqualTo(exchange);
        assertThat(found.source()).isEqualTo(exchange.source());
        assertThat(found.customerAccount()).contains(ACCOUNT);
        assertThat(found.bookedAt()).isEqualTo(NOW);
        assertThat(found.lines()).containsExactlyElementsOf(exchange.lines());
        assertThat(found.lines().get(0).foreignAmount()).isPresent();
    }

    @Test
    @DisplayName("Sin asientos, findAll devuelve una lista vacía")
    void withoutEntriesFindAllIsEmpty() {
        assertThat(repository.findAll()).isEmpty();
    }

    @Test
    @DisplayName("findAll devuelve los asientos en el orden en que se asentaron")
    void findAllReturnsTheEntriesInTheOrderTheyWereBooked() {
        JournalEntry later = aDeposit("20.00", NOW.plusSeconds(60));
        JournalEntry earlier = aDeposit("10.00", NOW);
        repository.save(later);
        repository.save(earlier);

        assertThat(repository.findAll()).containsExactly(earlier, later);
    }

    @Test
    @DisplayName("existsFor dice si ya hay un asiento de ese suceso")
    void existsForTellsWhetherTheSourceIsAlreadyBooked() {
        JournalEntry deposit = aDeposit("10.00", NOW);
        repository.save(deposit);

        assertThat(repository.existsFor(deposit.source())).isTrue();
        assertThat(repository.existsFor(new JournalSource(JournalSource.Kind.WITHDRAWAL, deposit.source().id())))
                .isFalse();
        assertThat(repository.existsFor(new JournalSource(JournalSource.Kind.DEPOSIT, UUID.randomUUID()))).isFalse();
    }

    @Test
    @DisplayName("Los argumentos son obligatorios")
    void theArgumentsAreRequired() {
        assertThatNullPointerException().isThrownBy(() -> repository.save(null));
        assertThatNullPointerException().isThrownBy(() -> repository.existsFor(null));
    }
}
