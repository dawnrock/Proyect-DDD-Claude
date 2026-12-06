package com.dawnrock.ddd.support;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.util.Currency;
import java.util.Optional;

import com.dawnrock.ddd.domain.model.CurrencyQuoteFactory;
import com.dawnrock.ddd.domain.model.ExchangeRate;
import com.dawnrock.ddd.domain.model.ExchangeRateProvider;

/**
 * Tipos de cambio de los tests de los servicios de aplicación: una tabla fija (GBP a 1,17 € y USD a 0,86 €, del 4 de
 * diciembre de 2026; cualquier otro par no se publica) y la factoría de cotizaciones con la política por defecto del
 * banco: margen del 0,5 % y 30 segundos de validez.
 */
public final class FixedExchangeRates {

    private static final LocalDate DATE = LocalDate.of(2026, 12, 4);

    private FixedExchangeRates() {
    }

    public static ExchangeRateProvider provider() {
        return FixedExchangeRates::rate;
    }

    public static CurrencyQuoteFactory factory(ExchangeRateProvider provider) {
        return new CurrencyQuoteFactory(provider, new BigDecimal("0.005"), Duration.ofSeconds(30));
    }

    private static Optional<ExchangeRate> rate(Currency from, Currency to) {
        if (!"EUR".equals(to.getCurrencyCode())) {
            return Optional.empty();
        }
        return switch (from.getCurrencyCode()) {
            case "GBP" -> Optional.of(new ExchangeRate(from, to, new BigDecimal("1.17"), DATE));
            case "USD" -> Optional.of(new ExchangeRate(from, to, new BigDecimal("0.86"), DATE));
            default -> Optional.empty();
        };
    }
}
