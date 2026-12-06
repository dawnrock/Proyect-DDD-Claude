package com.dawnrock.ddd.application;

import static com.dawnrock.ddd.application.ServiceTestSupport.ADMIN;
import static com.dawnrock.ddd.application.ServiceTestSupport.retailOpening;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import com.dawnrock.ddd.adapter.out.persistence.PersistenceTestAdapters;
import com.dawnrock.ddd.domain.model.CheckingAccountRepository;
import com.dawnrock.ddd.domain.model.CurrencyQuoteRepository;
import com.dawnrock.ddd.domain.model.DomainEventPublisher;
import com.dawnrock.ddd.domain.model.ExchangeRate;
import com.dawnrock.ddd.domain.model.ExchangeRateProvider;
import com.dawnrock.ddd.domain.model.ExchangeRateUnavailableException;
import com.dawnrock.ddd.domain.model.UnsupportedCurrencyPairException;
import com.dawnrock.ddd.support.ApplicationServicesFixture;
import com.dawnrock.ddd.support.MutableClock;

/** Cotizar un ingreso en otra divisa y canjear la cotización, con los adaptadores en memoria detrás de los puertos. */
class ForeignCurrencyDepositServiceTests {

    private static final Caller ADA = Caller.customer("ada");
    private static final Caller GRACE = Caller.customer("grace");

    private MutableClock clock;
    private CheckingAccountRepository accounts;
    private CurrencyQuoteRepository quotes;
    private DomainEventPublisher publisher;
    private List<String> askedToTheProvider;
    private RuntimeException providerFailure;
    private CheckingAccountQueryService queries;
    private AccountOpeningCommands opening;
    private ForeignCurrencyDepositCommands foreign;
    private UUID adaAccount;

    @BeforeEach
    void setUp() {
        clock = new MutableClock();
        accounts = spy(PersistenceTestAdapters.accounts());
        quotes = spy(PersistenceTestAdapters.quotes());
        publisher = mock(DomainEventPublisher.class);
        askedToTheProvider = new ArrayList<>();
        providerFailure = null;
        ExchangeRateProvider provider = (from, to) -> {
            askedToTheProvider.add(from.getCurrencyCode() + "->" + to.getCurrencyCode());
            if (providerFailure != null) {
                throw providerFailure;
            }
            return "GBP".equals(from.getCurrencyCode())
                    ? Optional.of(new ExchangeRate(from, to, new BigDecimal("1.17"), LocalDate.of(2026, 12, 4)))
                    : Optional.empty();
        };
        ApplicationServicesFixture fixture = ApplicationServicesFixture.builder()
                .accounts(accounts)
                .quotes(quotes)
                .publisher(publisher)
                .exchangeRates(provider)
                .clock(clock)
                .build();
        queries = fixture.queryService();
        opening = fixture.accountOpeningService();
        foreign = fixture.foreignCurrencyDepositService();
        adaAccount = opening.openAccount(ADMIN, retailOpening().build()).id();
    }

    private static QuoteDepositCommand hundredPounds(UUID accountId) {
        return new QuoteDepositCommand(accountId, new BigDecimal("100.00"), "GBP");
    }

    @Nested
    @DisplayName("Cotizar")
    class Quote {

        @Test
        @DisplayName("El titular obtiene la cotización con el tipo de mercado, el margen, el tipo aplicado y la caducidad")
        void theOwnerGetsAQuoteWithTheMarketRateTheMarginTheAppliedRateAndTheExpiry() {
            CurrencyQuoteSummary quote = foreign.quote(ADA, hundredPounds(adaAccount));

            assertThat(quote.accountId()).isEqualTo(adaAccount);
            assertThat(quote.originalAmount()).isEqualByComparingTo("100.00");
            assertThat(quote.originalCurrency()).isEqualTo("GBP");
            assertThat(quote.convertedAmount()).isEqualByComparingTo("116.42");
            assertThat(quote.accountCurrency()).isEqualTo("EUR");
            assertThat(quote.marketRate()).isEqualByComparingTo("1.17");
            assertThat(quote.margin()).isEqualByComparingTo("0.005");
            assertThat(quote.appliedRate()).isEqualByComparingTo("1.16415");
            assertThat(quote.rateDate()).isEqualTo(LocalDate.of(2026, 12, 4));
            assertThat(quote.quotedAt()).isEqualTo(clock.instant());
            assertThat(quote.expiresAt()).isEqualTo(clock.instant().plusSeconds(30));
        }

        @Test
        @DisplayName("La cotización queda guardada, sin usar, y la cuenta no cambia")
        void theQuoteIsSavedUnusedAndTheAccountDoesNotChange() {
            CurrencyQuoteSummary quote = foreign.quote(ADA, hundredPounds(adaAccount));

            assertThat(quotes.findById(quote.id())).hasValueSatisfying(saved -> {
                assertThat(saved.isRedeemed()).isFalse();
                assertThat(saved.accountId()).isEqualTo(adaAccount);
            });
            AccountDetails details = queries.findAccount(ADMIN, adaAccount);
            assertThat(details.balance()).isEqualByComparingTo("100.00");
            assertThat(details.transactions()).hasSize(1);
        }

        @Test
        @DisplayName("La cuenta de otro cliente es inexistente y no llega al proveedor ni se guarda nada")
        void anotherCustomersAccountIsNotFoundAndNeitherReachesTheProviderNorSavesAnything() {
            assertThatExceptionOfType(AccountNotFoundException.class)
                    .isThrownBy(() -> foreign.quote(GRACE, hundredPounds(adaAccount)));

            assertThat(askedToTheProvider).isEmpty();
            verify(quotes, never()).save(any());
        }

        @Test
        @DisplayName("Una cuenta desconocida lanza AccountNotFoundException")
        void anUnknownAccountThrowsAccountNotFoundException() {
            UUID unknown = UUID.randomUUID();

            assertThatExceptionOfType(AccountNotFoundException.class)
                    .isThrownBy(() -> foreign.quote(ADMIN, hundredPounds(unknown)))
                    .withMessageContaining(unknown.toString());
        }

        @Test
        @DisplayName("La divisa de la propia cuenta no se cotiza y no llega al proveedor (R34)")
        void theAccountsOwnCurrencyIsNotQuotedAndDoesNotReachTheProvider() {
            QuoteDepositCommand euros = new QuoteDepositCommand(adaAccount, BigDecimal.TEN, "EUR");

            assertThatExceptionOfType(UnsupportedCurrencyPairException.class)
                    .isThrownBy(() -> foreign.quote(ADA, euros));

            assertThat(askedToTheProvider).isEmpty();
            verify(quotes, never()).save(any());
        }

        @Test
        @DisplayName("Un par que el proveedor no publica lanza UnsupportedCurrencyPairException y no guarda nada")
        void aPairTheProviderDoesNotPublishThrowsUnsupportedCurrencyPairException() {
            QuoteDepositCommand yen = new QuoteDepositCommand(adaAccount, BigDecimal.TEN, "JPY");

            assertThatExceptionOfType(UnsupportedCurrencyPairException.class)
                    .isThrownBy(() -> foreign.quote(ADA, yen));

            assertThat(askedToTheProvider).containsExactly("JPY->EUR");
            verify(quotes, never()).save(any());
        }

        @Test
        @DisplayName("Si el proveedor no responde se propaga ExchangeRateUnavailableException y no se guarda nada")
        void ifTheProviderDoesNotAnswerExchangeRateUnavailableExceptionPropagates() {
            providerFailure = new ExchangeRateUnavailableException("tiempo de espera agotado", null);

            assertThatExceptionOfType(ExchangeRateUnavailableException.class)
                    .isThrownBy(() -> foreign.quote(ADA, hundredPounds(adaAccount)));

            verify(quotes, never()).save(any());
        }
    }

    @Test
    @DisplayName("El importe cotizado se redondea a los decimales de su divisa")
    void theQuotedAmountIsRoundedToItsCurrencyDigits() {
        CurrencyQuoteSummary quote = foreign.quote(ADA, new QuoteDepositCommand(adaAccount, new BigDecimal("10.005"),
                "GBP"));

        assertThat(quote.originalAmount()).isEqualByComparingTo("10.01");
    }
}
