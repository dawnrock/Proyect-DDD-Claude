package com.dawnrock.ddd.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Currency;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Contrato del puerto {@link CurrencyQuoteRepository}: lo que cumple cualquier implementación. Cada adaptador lo hereda
 * con un test que crea un repositorio vacío. Compara por contenido, no por referencia: una implementación real devuelve
 * otra instancia.
 */
public abstract class CurrencyQuoteRepositoryContract {

    protected static final UUID ACCOUNT = UUID.randomUUID();
    protected static final Instant NOW = Instant.parse("2026-12-06T10:00:00Z");

    protected CurrencyQuoteRepository repository;

    /** Un repositorio vacío, nuevo en cada test. */
    protected abstract CurrencyQuoteRepository createRepository();

    @BeforeEach
    void createEmptyRepository() {
        repository = createRepository();
    }

    protected static CurrencyQuote aQuote() {
        Currency pound = Currency.getInstance("GBP");
        ExchangeRate market = new ExchangeRate(pound, Currency.getInstance("EUR"), new BigDecimal("1.17123456"),
                LocalDate.of(2026, 12, 4));
        return CurrencyQuote.issue(ACCOUNT, new MonetaryAmount(new BigDecimal("100.00"), pound), market,
                new BigDecimal("0.005"), NOW, Duration.ofSeconds(30));
    }

    @Test
    @DisplayName("Una cotización guardada se recupera por su id con todos sus datos")
    void aSavedQuoteIsFoundByIdWithAllItsData() {
        CurrencyQuote quote = aQuote();

        repository.save(quote);

        CurrencyQuote found = repository.findById(quote.id()).orElseThrow();
        assertThat(found).isEqualTo(quote);
        assertThat(found.accountId()).isEqualTo(ACCOUNT);
        assertThat(found.originalAmount()).isEqualTo(quote.originalAmount());
        assertThat(found.marketRate().from()).isEqualTo(quote.marketRate().from());
        assertThat(found.marketRate().to()).isEqualTo(quote.marketRate().to());
        assertThat(found.marketRate().rate()).isEqualByComparingTo(quote.marketRate().rate());
        assertThat(found.marketRate().date()).isEqualTo(quote.marketRate().date());
        assertThat(found.margin()).isEqualByComparingTo(quote.margin());
        assertThat(found.appliedRate()).isEqualByComparingTo(quote.appliedRate());
        assertThat(found.convertedAmount()).isEqualTo(quote.convertedAmount());
        assertThat(found.quotedAt()).isEqualTo(quote.quotedAt());
        assertThat(found.expiresAt()).isEqualTo(quote.expiresAt());
        assertThat(found.isRedeemed()).isFalse();
    }

    @Test
    @DisplayName("Buscar una cotización inexistente no devuelve nada")
    void findingAMissingQuoteReturnsNothing() {
        assertThat(repository.findById(UUID.randomUUID())).isEmpty();
    }

    @Test
    @DisplayName("Una cotización canjeada y vuelta a guardar se recupera como usada, sin duplicarse")
    void aRedeemedQuoteSavedAgainIsFoundAsUsedWithoutDuplicating() {
        CurrencyQuote quote = aQuote();
        repository.save(quote);
        CurrencyQuote loaded = repository.findById(quote.id()).orElseThrow();

        loaded.redeem(ACCOUNT, NOW.plusSeconds(1));
        repository.save(loaded);

        assertThat(repository.findById(quote.id()).orElseThrow().isRedeemed()).isTrue();
    }

    @Test
    @DisplayName("Los argumentos son obligatorios")
    void theArgumentsAreRequired() {
        assertThatNullPointerException().isThrownBy(() -> repository.save(null));
        assertThatNullPointerException().isThrownBy(() -> repository.findById(null));
    }
}
