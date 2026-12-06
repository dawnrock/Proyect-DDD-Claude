package com.dawnrock.ddd.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;
import static org.assertj.core.api.Assertions.catchThrowable;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Currency;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class CurrencyQuoteTests {

    private static final Currency EURO = Currency.getInstance("EUR");
    private static final Currency POUND = Currency.getInstance("GBP");
    private static final Currency DOLLAR = Currency.getInstance("USD");
    private static final LocalDate RATE_DATE = LocalDate.of(2026, 12, 4);
    private static final Instant NOW = Instant.parse("2026-12-06T10:00:00Z");
    private static final Duration VALIDITY = Duration.ofSeconds(30);
    private static final BigDecimal MARGIN = new BigDecimal("0.005");
    private static final UUID ACCOUNT = UUID.randomUUID();

    private static ExchangeRate rate(Currency from, String rate) {
        return new ExchangeRate(from, EURO, new BigDecimal(rate), RATE_DATE);
    }

    private static MonetaryAmount amount(String value, Currency currency) {
        return new MonetaryAmount(new BigDecimal(value), currency);
    }

    private static CurrencyQuote hundredPounds() {
        return CurrencyQuote.issue(ACCOUNT, amount("100.00", POUND), rate(POUND, "1.17"), MARGIN, NOW, VALIDITY);
    }

    @Nested
    @DisplayName("Emitir una cotización (R34)")
    class Issue {

        @Test
        @DisplayName("El tipo aplicado descuenta el margen del banco al tipo de mercado")
        void theAppliedRateDeductsTheBankMarginFromTheMarketRate() {
            CurrencyQuote quote = hundredPounds();

            assertThat(quote.marketRate()).isEqualTo(rate(POUND, "1.17"));
            assertThat(quote.margin()).isEqualByComparingTo("0.005");
            assertThat(quote.appliedRate()).isEqualByComparingTo("1.16415");
        }

        @Test
        @DisplayName("El importe convertido es el original por el tipo aplicado, redondeado a la divisa de la cuenta")
        void theConvertedAmountIsTheOriginalTimesTheAppliedRateRoundedToTheAccountCurrency() {
            CurrencyQuote quote = hundredPounds();

            assertThat(quote.originalAmount()).isEqualTo(amount("100.00", POUND));
            assertThat(quote.convertedAmount()).isEqualTo(MonetaryAmount.euros("116.42"));
        }

        @Test
        @DisplayName("El tipo aplicado se redondea primero a 8 decimales con HALF_DOWN y el importe se calcula con él")
        void theAppliedRateIsRoundedFirstToEightDecimalsHalfDownAndTheAmountUsesIt() {
            CurrencyQuote quote = CurrencyQuote.issue(ACCOUNT, amount("100.00", DOLLAR), rate(DOLLAR, "0.857143"),
                    MARGIN, NOW, VALIDITY);

            // 0,857143 × 0,995 = 0,852857285: el empate se redondea hacia abajo, nunca a favor del cliente
            assertThat(quote.appliedRate()).isEqualTo(new BigDecimal("0.85285728"));
            assertThat(quote.convertedAmount()).isEqualTo(MonetaryAmount.euros("85.29"));
        }

        @Test
        @DisplayName("Caduca a los segundos de validez y nace sin usar")
        void itExpiresAfterTheValiditySecondsAndIsBornUnused() {
            CurrencyQuote quote = hundredPounds();

            assertThat(quote.quotedAt()).isEqualTo(NOW);
            assertThat(quote.expiresAt()).isEqualTo(NOW.plusSeconds(30));
            assertThat(quote.isRedeemed()).isFalse();
            assertThat(quote.accountId()).isEqualTo(ACCOUNT);
            assertThat(quote.id()).isNotNull();
        }

        @Test
        @DisplayName("Dos cotizaciones iguales son distintas: se identifican por su id")
        void twoQuotesWithTheSameDataAreDifferentTheyAreIdentifiedById() {
            assertThat(hundredPounds()).isNotEqualTo(hundredPounds());
        }

        @Test
        @DisplayName("El importe debe estar en la divisa de origen del tipo de cambio (R33)")
        void theAmountMustBeInTheSourceCurrencyOfTheRate() {
            assertThatExceptionOfType(CurrencyMismatchException.class).isThrownBy(
                    () -> CurrencyQuote.issue(ACCOUNT, amount("100.00", DOLLAR), rate(POUND, "1.17"), MARGIN, NOW,
                            VALIDITY));
        }

        @ParameterizedTest
        @CsvSource({"-0.001", "1", "1.5"})
        @DisplayName("El margen es una fracción desde cero hasta menos de uno")
        void theMarginIsAFractionFromZeroUpToLessThanOne(String margin) {
            assertThatExceptionOfType(IllegalArgumentException.class).isThrownBy(
                    () -> CurrencyQuote.issue(ACCOUNT, amount("100.00", POUND), rate(POUND, "1.17"),
                            new BigDecimal(margin), NOW, VALIDITY));
        }

        @Test
        @DisplayName("Sin margen el tipo aplicado es el de mercado")
        void withoutMarginTheAppliedRateIsTheMarketRate() {
            CurrencyQuote quote = CurrencyQuote.issue(ACCOUNT, amount("100.00", POUND), rate(POUND, "1.17"),
                    BigDecimal.ZERO, NOW, VALIDITY);

            assertThat(quote.appliedRate()).isEqualByComparingTo("1.17");
        }

        @ParameterizedTest
        @CsvSource({"0", "-5"})
        @DisplayName("La validez es positiva")
        void theValidityIsPositive(long seconds) {
            assertThatExceptionOfType(IllegalArgumentException.class).isThrownBy(
                    () -> CurrencyQuote.issue(ACCOUNT, amount("100.00", POUND), rate(POUND, "1.17"), MARGIN, NOW,
                            Duration.ofSeconds(seconds)));
        }

        @Test
        @DisplayName("El importe a cotizar debe ser positivo")
        void theAmountToQuoteMustBePositive() {
            assertThatExceptionOfType(InvalidValueException.class).isThrownBy(
                    () -> CurrencyQuote.issue(ACCOUNT, amount("0.00", POUND), rate(POUND, "1.17"), MARGIN, NOW,
                            VALIDITY));
        }

        @Test
        @DisplayName("No se cotiza un importe que, cambiado, se queda en cero en la divisa de la cuenta")
        void anAmountThatConvertsToZeroIsNotQuoted() {
            assertThatExceptionOfType(QuoteAmountTooSmallException.class).isThrownBy(
                    () -> CurrencyQuote.issue(ACCOUNT, amount("0.01", DOLLAR), rate(DOLLAR, "0.4"), MARGIN, NOW,
                            VALIDITY))
                    .satisfies(e -> assertThat(e.messageCode()).isEqualTo("error.currency-quote.too-small"));
        }

        @Test
        @DisplayName("Todos los datos son obligatorios")
        void allTheDataIsRequired() {
            MonetaryAmount original = amount("100.00", POUND);
            ExchangeRate market = rate(POUND, "1.17");
            assertThatNullPointerException().isThrownBy(
                    () -> CurrencyQuote.issue(null, original, market, MARGIN, NOW, VALIDITY));
            assertThatNullPointerException().isThrownBy(
                    () -> CurrencyQuote.issue(ACCOUNT, null, market, MARGIN, NOW, VALIDITY));
            assertThatNullPointerException().isThrownBy(
                    () -> CurrencyQuote.issue(ACCOUNT, original, null, MARGIN, NOW, VALIDITY));
            assertThatNullPointerException().isThrownBy(
                    () -> CurrencyQuote.issue(ACCOUNT, original, market, null, NOW, VALIDITY));
            assertThatNullPointerException().isThrownBy(
                    () -> CurrencyQuote.issue(ACCOUNT, original, market, MARGIN, null, VALIDITY));
            assertThatNullPointerException().isThrownBy(
                    () -> CurrencyQuote.issue(ACCOUNT, original, market, MARGIN, NOW, null));
        }
    }

    @Nested
    @DisplayName("Canjear una cotización (R35, R36)")
    class Redeem {

        @Test
        @DisplayName("Canjearla a tiempo devuelve el cambio con el importe original, el tipo aplicado y el convertido")
        void redeemingItInTimeReturnsTheConversion() {
            CurrencyQuote quote = hundredPounds();

            CurrencyConversion conversion = quote.redeem(ACCOUNT, NOW.plusSeconds(10));

            assertThat(conversion.original()).isEqualTo(amount("100.00", POUND));
            assertThat(conversion.appliedRate()).isEqualByComparingTo("1.16415");
            assertThat(conversion.converted()).isEqualTo(MonetaryAmount.euros("116.42"));
            assertThat(quote.isRedeemed()).isTrue();
        }

        @Test
        @DisplayName("Un instante antes de caducar todavía se puede canjear")
        void oneInstantBeforeItExpiresItCanStillBeRedeemed() {
            CurrencyQuote quote = hundredPounds();

            assertThat(quote.redeem(ACCOUNT, NOW.plusSeconds(30).minusNanos(1))).isNotNull();
        }

        @Test
        @DisplayName("Exactamente en el instante de caducidad ya no se puede canjear (R35)")
        void exactlyAtTheExpiryInstantItCannotBeRedeemed() {
            CurrencyQuote quote = hundredPounds();
            UUID id = quote.id();

            assertThatExceptionOfType(QuoteExpiredException.class)
                    .isThrownBy(() -> quote.redeem(ACCOUNT, NOW.plusSeconds(30)))
                    .satisfies(error -> {
                        assertThat(error.messageCode()).isEqualTo("error.currency-quote.expired");
                        assertThat(error.messageArguments()).containsExactly(id.toString());
                    });
            assertThat(quote.isRedeemed()).isFalse();
        }

        @Test
        @DisplayName("Una cotización caducada no se puede canjear aunque pase mucho tiempo")
        void anExpiredQuoteCannotBeRedeemedEvenMuchLater() {
            CurrencyQuote quote = hundredPounds();

            assertThatExceptionOfType(QuoteExpiredException.class)
                    .isThrownBy(() -> quote.redeem(ACCOUNT, NOW.plus(Duration.ofDays(1))));
        }

        @Test
        @DisplayName("Una cotización solo se canjea una vez (R36)")
        void aQuoteIsRedeemedAtMostOnce() {
            CurrencyQuote quote = hundredPounds();
            quote.redeem(ACCOUNT, NOW.plusSeconds(1));

            assertThatExceptionOfType(QuoteAlreadyRedeemedException.class)
                    .isThrownBy(() -> quote.redeem(ACCOUNT, NOW.plusSeconds(2)))
                    .satisfies(error -> assertThat(error.messageCode()).isEqualTo("error.currency-quote.redeemed"));
        }

        @Test
        @DisplayName("Una cotización usada que además caducó se rechaza como ya usada")
        void anAlreadyRedeemedQuoteThatAlsoExpiredIsRejectedAsRedeemed() {
            CurrencyQuote quote = hundredPounds();
            quote.redeem(ACCOUNT, NOW.plusSeconds(1));

            assertThatExceptionOfType(QuoteAlreadyRedeemedException.class)
                    .isThrownBy(() -> quote.redeem(ACCOUNT, NOW.plusSeconds(60)));
        }

        @Test
        @DisplayName("Solo se canjea en la cuenta para la que se emitió (R36)")
        void itIsOnlyRedeemedOnTheAccountItWasIssuedFor() {
            CurrencyQuote quote = hundredPounds();

            assertThatExceptionOfType(IllegalArgumentException.class)
                    .isThrownBy(() -> quote.redeem(UUID.randomUUID(), NOW.plusSeconds(1)));
            assertThat(quote.isRedeemed()).isFalse();
        }

        @Test
        @DisplayName("El canje exige la cuenta y el instante")
        void redeemingRequiresTheAccountAndTheInstant() {
            CurrencyQuote quote = hundredPounds();

            assertThatNullPointerException().isThrownBy(() -> quote.redeem(null, NOW));
            assertThatNullPointerException().isThrownBy(() -> quote.redeem(ACCOUNT, null));
        }
    }

    @Nested
    @DisplayName("Evento del cambio de divisa (R39)")
    class ExchangeEvent {

        @Test
        @DisplayName("Un canje registra un evento con las cifras del cambio y lo entrega una sola vez")
        void aRedemptionRecordsOneEventWithTheFiguresOfTheExchange() {
            CurrencyQuote quote = hundredPounds();
            Instant redeemedAt = NOW.plusSeconds(10);

            quote.redeem(ACCOUNT, redeemedAt);

            assertThat(quote.pullDomainEvents()).containsExactly(new CurrencyExchanged(ACCOUNT, quote.id(),
                    amount("100.00", POUND), new BigDecimal("1.17"), quote.appliedRate(),
                    MonetaryAmount.euros("117.00"), MonetaryAmount.euros("116.42"), MonetaryAmount.euros("0.58"),
                    redeemedAt));
            assertThat(quote.pullDomainEvents()).isEmpty();
        }

        @Test
        @DisplayName("Una cotización nueva o reconstituida no trae eventos")
        void aNewOrReconstitutedQuoteHasNoEvents() {
            CurrencyQuote quote = hundredPounds();

            CurrencyQuote restored = CurrencyQuote.reconstitute(quote.id(), quote.accountId(), quote.originalAmount(),
                    quote.marketRate(), quote.margin(), quote.appliedRate(), quote.convertedAmount(),
                    quote.quotedAt(), quote.expiresAt(), true);

            assertThat(quote.pullDomainEvents()).isEmpty();
            assertThat(restored.pullDomainEvents()).isEmpty();
        }

        @Test
        @DisplayName("Un canje rechazado (caducada, usada o de otra cuenta) no registra nada")
        void aRejectedRedemptionRecordsNothing() {
            CurrencyQuote expired = hundredPounds();
            CurrencyQuote used = hundredPounds();
            used.redeem(ACCOUNT, NOW.plusSeconds(1));
            used.pullDomainEvents();
            CurrencyQuote other = hundredPounds();

            catchThrowable(() -> expired.redeem(ACCOUNT, NOW.plusSeconds(30)));
            catchThrowable(() -> used.redeem(ACCOUNT, NOW.plusSeconds(2)));
            catchThrowable(() -> other.redeem(UUID.randomUUID(), NOW.plusSeconds(1)));

            assertThat(List.of(expired, used, other)).allSatisfy(quote ->
                    assertThat(quote.pullDomainEvents()).isEmpty());
        }
    }

    @Nested
    @DisplayName("Reconstitución desde la persistencia")
    class Reconstitution {

        @Test
        @DisplayName("Una cotización reconstituida conserva todos sus datos, su identidad y si se usó")
        void aReconstitutedQuoteKeepsAllItsDataItsIdentityAndWhetherItWasUsed() {
            CurrencyQuote original = hundredPounds();
            original.redeem(ACCOUNT, NOW.plusSeconds(1));

            CurrencyQuote restored = CurrencyQuote.reconstitute(original.id(), original.accountId(),
                    original.originalAmount(), original.marketRate(), original.margin(), original.appliedRate(),
                    original.convertedAmount(), original.quotedAt(), original.expiresAt(), true);

            assertThat(restored).isEqualTo(original);
            assertThat(restored.originalAmount()).isEqualTo(original.originalAmount());
            assertThat(restored.marketRate()).isEqualTo(original.marketRate());
            assertThat(restored.appliedRate()).isEqualByComparingTo(original.appliedRate());
            assertThat(restored.convertedAmount()).isEqualTo(original.convertedAmount());
            assertThat(restored.expiresAt()).isEqualTo(original.expiresAt());
            assertThat(restored.isRedeemed()).isTrue();
        }

        @Test
        @DisplayName("Lo guardado debe ser coherente: el tipo aplicado y el importe convertido salen del tipo de mercado")
        void whatIsStoredMustBeConsistent() {
            CurrencyQuote original = hundredPounds();

            assertThat(catchThrowable(() -> CurrencyQuote.reconstitute(original.id(),
                    original.accountId(), original.originalAmount(), original.marketRate(), original.margin(),
                    new BigDecimal("1.5"), original.convertedAmount(), original.quotedAt(), original.expiresAt(),
                    false))).isInstanceOf(IllegalStateException.class);
            assertThat(catchThrowable(() -> CurrencyQuote.reconstitute(original.id(),
                    original.accountId(), original.originalAmount(), original.marketRate(), original.margin(),
                    original.appliedRate(), MonetaryAmount.euros("999.00"), original.quotedAt(), original.expiresAt(),
                    false))).isInstanceOf(IllegalStateException.class);
        }

        @Test
        @DisplayName("Una cotización que caduca antes de emitirse no es coherente")
        void aQuoteThatExpiresBeforeItWasIssuedIsNotConsistent() {
            CurrencyQuote original = hundredPounds();

            assertThat(catchThrowable(() -> CurrencyQuote.reconstitute(original.id(),
                    original.accountId(), original.originalAmount(), original.marketRate(), original.margin(),
                    original.appliedRate(), original.convertedAmount(), original.quotedAt(),
                    original.quotedAt().minusSeconds(1), false))).isInstanceOf(IllegalStateException.class);
        }
    }

    @Nested
    @DisplayName("Margen ganado de una cotización (R40)")
    class MarginEarned {

        @Test
        @DisplayName("100 GBP al 1,17 con un 0,5 % valen 117,00 al mercado, 116,42 convertidos y 0,58 de margen")
        void oneHundredPoundsAtTheMarketRateEarnFiftyEightCents() {
            CurrencyQuote quote = hundredPounds();

            assertThat(quote.marketValue()).isEqualTo(MonetaryAmount.euros("117.00"));
            assertThat(quote.convertedAmount()).isEqualTo(MonetaryAmount.euros("116.42"));
            assertThat(quote.marginEarned()).isEqualTo(MonetaryAmount.euros("0.58"));
        }

        @Test
        @DisplayName("Sin margen el banco no gana nada")
        void aZeroMarginEarnsNothing() {
            CurrencyQuote quote = CurrencyQuote.issue(ACCOUNT, amount("100.00", POUND), rate(POUND, "1.17"),
                    BigDecimal.ZERO, NOW, VALIDITY);

            assertThat(quote.marketValue()).isEqualTo(MonetaryAmount.euros("117.00"));
            assertThat(quote.marginEarned()).isEqualTo(MonetaryAmount.euros("0.00"));
        }

        @ParameterizedTest
        @CsvSource({"0.01, 1.17", "1.00, 1.17", "37.45, 0.857143", "100.00, 1.17", "999.99, 0.93", "12345.67, 1.0831"})
        @DisplayName("El valor de mercado es el convertido más el margen, y el margen nunca es negativo")
        void theMarketValueIsTheConvertedAmountPlusTheMarginAndNeverNegative(String original, String marketRate) {
            CurrencyQuote quote = CurrencyQuote.issue(ACCOUNT, amount(original, POUND), rate(POUND, marketRate),
                    MARGIN, NOW, VALIDITY);

            assertThat(quote.marginEarned().isNegative()).isFalse();
            assertThat(quote.convertedAmount().add(quote.marginEarned())).isEqualTo(quote.marketValue());
        }
    }
}
