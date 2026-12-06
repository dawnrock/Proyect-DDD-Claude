package com.dawnrock.ddd.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import com.dawnrock.ddd.domain.model.CurrencyQuote;
import com.dawnrock.ddd.domain.model.CurrencyQuoteRepository;
import com.dawnrock.ddd.domain.model.CurrencyQuoteRepositoryContract;
import com.dawnrock.ddd.domain.model.QuoteAlreadyRedeemedException;

class JpaCurrencyQuoteRepositoryTests extends CurrencyQuoteRepositoryContract {

    private CurrencyQuoteRepository adapter;

    /** El adaptador sobre la base del test, con cada llamada en su propia transacción. */
    @Override
    protected CurrencyQuoteRepository createRepository() {
        JpaTestDatabase.clear();
        adapter = new JpaCurrencyQuoteRepository(JpaTestDatabase.bean(CurrencyQuoteJpaRepository.class));
        return new CurrencyQuoteRepository() {
            @Override
            public CurrencyQuote save(CurrencyQuote quote) {
                return JpaTestDatabase.inTransaction(() -> adapter.save(quote));
            }

            @Override
            public Optional<CurrencyQuote> findById(UUID id) {
                return JpaTestDatabase.inTransaction(() -> adapter.findById(id));
            }
        };
    }

    @Test
    @DisplayName("Una cotización se lee de la base como otra instancia, con los decimales guardados")
    void aQuoteIsReadFromTheDatabaseAsAnotherInstance() {
        CurrencyQuote quote = aQuote();
        repository.save(quote);

        CurrencyQuote found = repository.findById(quote.id()).orElseThrow();

        assertThat(found).isNotSameAs(quote).isEqualTo(quote);
        assertThat(found.appliedRate()).isEqualByComparingTo("1.16537839");
    }

    @Test
    @DisplayName("Un cambio en una cotización no llega a la base hasta que se guarda")
    void aChangeToAQuoteDoesNotReachTheDatabaseUntilItIsSaved() {
        CurrencyQuote quote = aQuote();
        repository.save(quote);

        quote.redeem(ACCOUNT, NOW.plusSeconds(1));
        assertThat(repository.findById(quote.id()).orElseThrow().isRedeemed()).isFalse();

        repository.save(quote);
        assertThat(repository.findById(quote.id()).orElseThrow().isRedeemed()).isTrue();
    }

    @Test
    @DisplayName("Si otra unidad de trabajo la canjeó antes, guardarla lanza QuoteAlreadyRedeemedException (R36)")
    void ifAnotherUnitOfWorkRedeemedItFirstSavingItThrowsQuoteAlreadyRedeemedException() {
        CurrencyQuote quote = aQuote();
        repository.save(quote);
        JdbcTemplate jdbc = JpaTestDatabase.bean(JdbcTemplate.class);

        assertThatExceptionOfType(QuoteAlreadyRedeemedException.class).isThrownBy(() -> JpaTestDatabase.inTransaction(() -> {
            CurrencyQuote mine = adapter.findById(quote.id()).orElseThrow();
            // Otra unidad de trabajo (otra instancia de la aplicación) la canjea y confirma entre mi lectura y mi guardado
            jdbc.update("update currency_quote set redeemed = true, version = version + 1 where id = ?", quote.id());
            mine.redeem(ACCOUNT, NOW.plusSeconds(1));
            return adapter.save(mine);
        })).satisfies(error -> assertThat(error.messageCode()).isEqualTo("error.currency-quote.redeemed"));
    }
}
