package com.dawnrock.ddd.domain.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Currency;
import java.util.Objects;
import java.util.UUID;

/**
 * La revalorización de la posición en una divisa (#261): el tipo de mercado de un día con el que se pone la posición al
 * valor del día. Es un objeto de valor y se guarda con su asiento, así el libro sabe el último tipo y su fecha sin
 * preguntar al proveedor.
 *
 * @param currency la divisa revalorizada: una extranjera, nunca la del libro
 * @param rate     euros por unidad de {@code currency}; mayor que cero y con 12 decimales (los demás se redondean)
 * @param rateDate el día al que corresponde el tipo
 */
public record Revaluation(Currency currency, BigDecimal rate, LocalDate rateDate) {

    /** Comprueba los componentes, redondea el tipo a 12 decimales y exige que sea positivo. */
    public Revaluation {
        Objects.requireNonNull(currency, "La divisa revalorizada es obligatoria");
        Objects.requireNonNull(rate, "El tipo de la revalorización es obligatorio");
        Objects.requireNonNull(rateDate, "La fecha del tipo de la revalorización es obligatoria");
        if (currency.equals(JournalLine.LEDGER_CURRENCY)) {
            throw new IllegalArgumentException("No se revaloriza la divisa del libro: " + currency);
        }
        // Siempre con 12 decimales, lo que cabe en numeric(24, 12): lo guardado se reconstruye igual (y es igual) que lo emitido
        BigDecimal stored = rate.setScale(ExchangeRate.MAX_RATE_DIGITS, RoundingMode.HALF_EVEN);
        if (stored.signum() <= 0) {
            throw new IllegalArgumentException("El tipo de la revalorización debe ser positivo: " + rate);
        }
        rate = stored;
    }

    /**
     * La revalorización con el tipo de una divisa al euro.
     *
     * @param rate tipo de cambio de la divisa al euro, con su fecha
     * @return la revalorización de esa divisa a ese tipo y fecha
     * @throws IllegalArgumentException si el tipo no es de una divisa a la del libro
     */
    public static Revaluation of(ExchangeRate rate) {
        Objects.requireNonNull(rate, "El tipo de cambio es obligatorio");
        if (!JournalLine.LEDGER_CURRENCY.equals(rate.to())) {
            throw new IllegalArgumentException("Se revaloriza con el tipo de una divisa al euro: " + rate.from()
                    + " a " + rate.to());
        }
        return new Revaluation(rate.from(), rate.rate(), rate.date());
    }

    /**
     * La fuente del asiento (R46): determinista a partir de la divisa y de la fecha del tipo, no de su valor. Una divisa se
     * revaloriza como mucho una vez por fecha del tipo.
     *
     * @return la fuente del asiento, única por divisa y fecha del tipo
     */
    public JournalSource source() {
        String name = "REVALUATION:%s:%s".formatted(currency.getCurrencyCode(), rateDate);
        return new JournalSource(JournalSource.Kind.REVALUATION, UUID.nameUUIDFromBytes(
                name.getBytes(StandardCharsets.UTF_8)));
    }

    /** El valor en euros de un importe en la divisa revalorizada, redondeado a céntimos (R12). */
    MonetaryAmount valueOf(MonetaryAmount foreignAmount) {
        return new ExchangeRate(currency, JournalLine.LEDGER_CURRENCY, rate, rateDate).convert(foreignAmount);
    }
}
