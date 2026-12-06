package com.dawnrock.ddd.adapter.out.exchangerate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Currency;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import com.dawnrock.ddd.domain.model.ExchangeRate;
import com.dawnrock.ddd.domain.model.ExchangeRateProvider;

/**
 * Adaptador de salida simulado del puerto {@link ExchangeRateProvider}: una tabla fija, sin red, para el desarrollo, los
 * tests y las pruebas de contrato (#257). Es el proveedor por defecto; el real se elige con
 * {@code app.exchange-rates.provider=frankfurter}.
 *
 * <ul>
 *   <li>USD a EUR: 0,86</li>
 *   <li>GBP a EUR: 1,17</li>
 *   <li>CHF a EUR: 1,08</li>
 * </ul>
 *
 * Todos con la fecha de la tabla (4 de diciembre de 2026). Cualquier otro par no se publica (vacío).
 */
@Component
@ConditionalOnProperty(name = "app.exchange-rates.provider", havingValue = "fake", matchIfMissing = true)
class FakeExchangeRateProvider implements ExchangeRateProvider {

    private static final Currency EURO = Currency.getInstance("EUR");
    private static final LocalDate TABLE_DATE = LocalDate.of(2026, 12, 4);
    private static final Map<Currency, BigDecimal> TO_EUR = Map.of(
            Currency.getInstance("USD"), new BigDecimal("0.86"),
            Currency.getInstance("GBP"), new BigDecimal("1.17"),
            Currency.getInstance("CHF"), new BigDecimal("1.08"));

    @Override
    public Optional<ExchangeRate> currentRate(Currency from, Currency to) {
        Objects.requireNonNull(from, "La divisa de origen es obligatoria");
        Objects.requireNonNull(to, "La divisa de destino es obligatoria");
        if (!EURO.equals(to)) {
            return Optional.empty();
        }
        return Optional.ofNullable(TO_EUR.get(from)).map(rate -> new ExchangeRate(from, to, rate, TABLE_DATE));
    }
}
