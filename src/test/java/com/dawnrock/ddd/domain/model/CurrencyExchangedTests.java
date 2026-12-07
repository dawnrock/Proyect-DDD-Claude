package com.dawnrock.ddd.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Currency;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class CurrencyExchangedTests {

    private static final MonetaryAmount HUNDRED_POUNDS =
            new MonetaryAmount(new BigDecimal("100.00"), Currency.getInstance("GBP"));
    private static final Instant NOW = Instant.parse("2026-12-06T10:00:00Z");

    private static CurrencyExchanged exchange(String marketValue, String converted, String margin) {
        return new CurrencyExchanged(UUID.randomUUID(), UUID.randomUUID(), HUNDRED_POUNDS, new BigDecimal("1.17"),
                new BigDecimal("1.16415000"), MonetaryAmount.euros(marketValue), MonetaryAmount.euros(converted),
                MonetaryAmount.euros(margin), NOW);
    }

    @Test
    @DisplayName("Un cambio cuyo valor de mercado es lo convertido más el margen se acepta")
    void anExchangeWhoseMarketValueIsTheConvertedAmountPlusTheMarginIsAccepted() {
        CurrencyExchanged event = exchange("117.00", "116.42", "0.58");

        assertThat(event.marginEarned()).isEqualTo(MonetaryAmount.euros("0.58"));
        assertThat(event.occurredOn()).isEqualTo(NOW);
    }

    @Test
    @DisplayName("Un cambio donde el valor de mercado no es lo convertido más el margen se rechaza")
    void anExchangeWhereTheMarketValueIsNotTheConvertedAmountPlusTheMarginIsRejected() {
        assertThatIllegalArgumentException().isThrownBy(() -> exchange("117.00", "116.42", "0.60"));
    }

    @Test
    @DisplayName("Un cambio con margen negativo se rechaza")
    void anExchangeWithANegativeMarginIsRejected() {
        assertThatIllegalArgumentException().isThrownBy(() -> exchange("116.00", "116.42", "-0.42"));
    }

    @Test
    @DisplayName("Todos los datos del cambio son obligatorios")
    void everyFieldOfTheExchangeIsRequired() {
        assertThatNullPointerException().isThrownBy(() -> new CurrencyExchanged(null, UUID.randomUUID(),
                HUNDRED_POUNDS, BigDecimal.ONE, BigDecimal.ONE, MonetaryAmount.euros("1"), MonetaryAmount.euros("1"),
                MonetaryAmount.euros("0"), NOW));
    }
}
