package com.dawnrock.ddd.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.tuple;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Currency;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.dawnrock.ddd.adapter.out.persistence.PersistenceTestAdapters;
import com.dawnrock.ddd.domain.model.CheckingAccountRepository;
import com.dawnrock.ddd.domain.model.CurrencyExchanged;
import com.dawnrock.ddd.domain.model.ExchangeRate;
import com.dawnrock.ddd.domain.model.ExchangeRateProvider;
import com.dawnrock.ddd.domain.model.ExchangeRateUnavailableException;
import com.dawnrock.ddd.domain.model.JournalEntry;
import com.dawnrock.ddd.domain.model.JournalEntryRepository;
import com.dawnrock.ddd.domain.model.JournalSource;
import com.dawnrock.ddd.domain.model.MonetaryAmount;
import com.dawnrock.ddd.domain.model.MoneyDeposited;
import com.dawnrock.ddd.support.RacingJournal;
import com.dawnrock.ddd.support.TestAccounts;

class RevaluationServiceTests {

    private static final Instant NOW = Instant.parse("2026-12-07T16:00:00Z");
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 7);
    private static final Caller ADMIN = Caller.administrator("admin");
    private static final Currency EUR = Currency.getInstance("EUR");
    private static final Currency GBP = Currency.getInstance("GBP");
    private static final Currency USD = Currency.getInstance("USD");

    private JournalEntryRepository journal;
    private CheckingAccountRepository accounts;
    private final Map<Currency, Optional<ExchangeRate>> rates = new HashMap<>();
    private final List<Currency> asked = new ArrayList<>();
    private Currency unavailable;
    private RevaluationService service;

    @BeforeEach
    void setUp() {
        journal = PersistenceTestAdapters.journal();
        accounts = PersistenceTestAdapters.accounts();
        service = newService(journal);
    }

    private RevaluationService newService(JournalEntryRepository repository) {
        ExchangeRateProvider provider = (from, to) -> {
            asked.add(from);
            if (from.equals(unavailable)) {
                throw new ExchangeRateUnavailableException("tiempo de espera agotado", null);
            }
            return rates.getOrDefault(from, Optional.empty());
        };
        return new RevaluationService(repository, provider, PersistenceTestAdapters.unitOfWork(),
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private void rate(Currency currency, String rate, LocalDate date) {
        rates.put(currency, Optional.of(new ExchangeRate(currency, EUR, new BigDecimal(rate), date)));
    }

    /** Un cambio de divisa de {@code original} a 1,17 (libras) o 0,86 (dólares): la posición vale lo asentado. */
    private void exchange(Currency currency, String original, String marketValue) {
        journal.save(JournalEntry.forCurrencyExchange(new CurrencyExchanged(UUID.randomUUID(), UUID.randomUUID(),
                new MonetaryAmount(new BigDecimal(original), currency), new BigDecimal("1.17"),
                new BigDecimal("1.16415000"), MonetaryAmount.euros(marketValue), MonetaryAmount.euros(marketValue),
                MonetaryAmount.euros("0.00"), NOW)));
    }

    @Test
    @DisplayName("Con un tipo más alto la posición gana: se asienta la ganancia y la pasada lo cuenta como asentada")
    void aHigherRateBooksAGain() {
        exchange(GBP, "100.00", "117.00");
        rate(GBP, "1.19", TODAY);

        RevaluationResult result = service.revalue(ADMIN);

        assertThat(result.currencies()).hasSize(1);
        CurrencyRevaluation pounds = result.currencies().get(0);
        assertThat(pounds.currency()).isEqualTo("GBP");
        assertThat(pounds.status()).isEqualTo(CurrencyRevaluation.BOOKED);
        assertThat(pounds.difference()).isEqualByComparingTo("2.00");
        assertThat(pounds.rate()).hasValueSatisfying(rate -> assertThat(rate).isEqualByComparingTo("1.19"));
        assertThat(pounds.rateDate()).contains(TODAY);
        assertThat(result.booked()).isEqualTo(1);
        assertThat(journal.findAll()).hasSize(2);
        JournalEntry entry = journal.findAll().stream()
                .filter(booked -> booked.source().kind() == JournalSource.Kind.REVALUATION).findFirst().orElseThrow();
        assertThat(entry.bookedAt()).isEqualTo(NOW);
    }

    @Test
    @DisplayName("Con un tipo más bajo la posición pierde: la diferencia es negativa")
    void aLowerRateBooksALoss() {
        exchange(GBP, "100.00", "117.00");
        rate(GBP, "1.15", TODAY);

        CurrencyRevaluation pounds = service.revalue(ADMIN).currencies().get(0);

        assertThat(pounds.status()).isEqualTo(CurrencyRevaluation.BOOKED);
        assertThat(pounds.difference()).isEqualByComparingTo("-2.00");
    }

    @Test
    @DisplayName("Con el tipo con el que está asentada no hay diferencia: queda sin cambios y no se asienta nada")
    void theSameRateLeavesItUnchanged() {
        exchange(GBP, "100.00", "117.00");
        rate(GBP, "1.17", TODAY);

        RevaluationResult result = service.revalue(ADMIN);

        CurrencyRevaluation pounds = result.currencies().get(0);
        assertThat(pounds.status()).isEqualTo(CurrencyRevaluation.UNCHANGED);
        assertThat(pounds.difference()).isEqualByComparingTo("0.00");
        assertThat(pounds.rate()).isPresent();
        assertThat(result.booked()).isZero();
        assertThat(journal.findAll()).hasSize(1);
    }

    @Test
    @DisplayName("Con el tipo de una fecha ya revalorizada no se asienta nada más, aunque el tipo sea otro (R46)")
    void aSecondPassWithTheSameRateDateBooksNothing() {
        exchange(GBP, "100.00", "117.00");
        rate(GBP, "1.19", TODAY);
        service.revalue(ADMIN);
        rate(GBP, "1.25", TODAY);

        RevaluationResult second = service.revalue(ADMIN);

        CurrencyRevaluation pounds = second.currencies().get(0);
        assertThat(pounds.status()).isEqualTo(CurrencyRevaluation.ALREADY_REVALUED);
        assertThat(pounds.difference()).isEqualByComparingTo("0.00");
        assertThat(pounds.rate()).hasValueSatisfying(rate -> assertThat(rate).isEqualByComparingTo("1.25"));
        assertThat(pounds.rateDate()).contains(TODAY);
        assertThat(journal.findAll()).hasSize(2);
    }

    @Test
    @DisplayName("Con el tipo de otra fecha se vuelve a revalorizar desde el valor ya revalorizado")
    void aNewRateDateRevaluesFromTheAlreadyRevaluedValue() {
        exchange(GBP, "100.00", "117.00");
        rate(GBP, "1.19", TODAY);
        service.revalue(ADMIN);
        rate(GBP, "1.16", TODAY.plusDays(1));

        CurrencyRevaluation pounds = service.revalue(ADMIN).currencies().get(0);

        assertThat(pounds.status()).isEqualTo(CurrencyRevaluation.BOOKED);
        assertThat(pounds.difference()).isEqualByComparingTo("-3.00");
        assertThat(journal.findAll()).hasSize(3);
    }

    @Test
    @DisplayName("Un par que el proveedor no publica queda sin tipo y las demás divisas se asientan igual")
    void aPairTheProviderDoesNotPublishIsReportedAndTheRestIsBooked() {
        exchange(GBP, "100.00", "117.00");
        exchange(USD, "100.00", "86.00");
        rate(GBP, "1.19", TODAY);

        RevaluationResult result = service.revalue(ADMIN);

        assertThat(result.currencies()).extracting(CurrencyRevaluation::currency, CurrencyRevaluation::status)
                .containsExactly(tuple("GBP", CurrencyRevaluation.BOOKED),
                        tuple("USD", CurrencyRevaluation.NO_RATE));
        CurrencyRevaluation dollars = result.currencies().get(1);
        assertThat(dollars.rate()).isEmpty();
        assertThat(dollars.rateDate()).isEmpty();
        assertThat(dollars.difference()).isEqualByComparingTo("0.00");
        assertThat(journal.findAll()).hasSize(3);
    }

    @Test
    @DisplayName("Si el proveedor falla en la segunda divisa no se asienta nada, ni siquiera la primera")
    void aProviderFailureOnTheSecondCurrencyBooksNothing() {
        exchange(GBP, "100.00", "117.00");
        exchange(USD, "100.00", "86.00");
        rate(GBP, "1.19", TODAY);
        rate(USD, "0.90", TODAY);
        unavailable = USD;

        assertThatExceptionOfType(ExchangeRateUnavailableException.class).isThrownBy(() -> service.revalue(ADMIN));

        assertThat(asked).containsExactly(GBP, USD);
        assertThat(journal.findAll()).hasSize(2);
    }

    @Test
    @DisplayName("Las divisas salen ordenadas por código y la del libro no se revaloriza")
    void currenciesAreSortedByCodeAndTheLedgerCurrencyIsNotRevalued() {
        var ada = TestAccounts.anAccount().initialDeposit("50.00").open();
        accounts.save(ada);
        journal.save(JournalEntry.forDeposit(new MoneyDeposited(ada.id(), UUID.randomUUID(),
                MonetaryAmount.euros("50.00"), NOW)));
        exchange(USD, "100.00", "86.00");
        exchange(GBP, "100.00", "117.00");
        rate(GBP, "1.17", TODAY);
        rate(USD, "0.86", TODAY);

        RevaluationResult result = service.revalue(ADMIN);

        assertThat(result.currencies()).extracting(CurrencyRevaluation::currency).containsExactly("GBP", "USD");
        assertThat(asked).doesNotContain(EUR);
    }

    @Test
    @DisplayName("Sin posición en divisa no hay nada que revalorizar y no se pregunta por ningún tipo")
    void withoutAForeignPositionThereIsNothingToRevalue() {
        RevaluationResult result = service.revalue(ADMIN);

        assertThat(result.currencies()).isEmpty();
        assertThat(result.booked()).isZero();
        assertThat(asked).isEmpty();
    }

    @Test
    @DisplayName("La tarea diaria revaloriza como administrador del sistema")
    void theSystemCallerCanRevalue() {
        exchange(GBP, "100.00", "117.00");
        rate(GBP, "1.19", TODAY);

        assertThat(service.revalue(Caller.system()).booked()).isEqualTo(1);
    }

    @Test
    @DisplayName("Un cliente no puede revalorizar (R41): no se pregunta por ningún tipo ni se asienta nada")
    void aCustomerCannotRevalue() {
        exchange(GBP, "100.00", "117.00");
        rate(GBP, "1.19", TODAY);

        assertThatExceptionOfType(ForbiddenOperationException.class)
                .isThrownBy(() -> service.revalue(Caller.customer("ada")))
                .satisfies(error -> assertThat(error.messageCode()).isEqualTo("error.forbidden.revaluation"));

        assertThat(asked).isEmpty();
        assertThat(journal.findAll()).hasSize(1);
    }

    @Test
    @DisplayName("Si otra pasada gana la carrera al guardar, esta divisa queda como ya revalorizada")
    void losingTheRaceOnTheUniqueSourceReportsAlreadyRevalued() {
        exchange(GBP, "100.00", "117.00");
        rate(GBP, "1.19", TODAY);
        JournalEntryRepository racing = new RacingJournal(journal);

        CurrencyRevaluation pounds = newService(racing).revalue(ADMIN).currencies().get(0);

        assertThat(pounds.status()).isEqualTo(CurrencyRevaluation.ALREADY_REVALUED);
        assertThat(pounds.difference()).isEqualByComparingTo("0.00");
        assertThat(journal.findAll()).hasSize(1);
    }
}
