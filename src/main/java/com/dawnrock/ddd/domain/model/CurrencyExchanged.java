package com.dawnrock.ddd.domain.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Se ha canjeado una cotización: el banco ha cambiado un importe en otra divisa por euros (#259). Lo registra
 * {@link CurrencyQuote}, que conoce el tipo de mercado, el margen y su propio id; la aplicación lo publica junto con el
 * {@link MoneyDeposited} del importe convertido. De él sale el asiento del cambio (R39).
 *
 * @param accountId   cuenta en la que se ingresa lo convertido
 * @param quoteId     cotización canjeada; identifica el cambio
 * @param original    importe entregado, en la divisa de origen
 * @param marketRate  tipo de mercado, sin margen
 * @param appliedRate tipo aplicado al cliente
 * @param marketValue lo que vale el importe original al tipo de mercado, en la divisa de la cuenta
 * @param converted   lo que recibe el cliente
 * @param marginEarned margen ganado por el banco: valor de mercado menos lo convertido (R40)
 * @param occurredOn  instante del canje
 */
public record CurrencyExchanged(UUID accountId, UUID quoteId, MonetaryAmount original, BigDecimal marketRate,
                                BigDecimal appliedRate, MonetaryAmount marketValue, MonetaryAmount converted,
                                MonetaryAmount marginEarned, Instant occurredOn) implements DomainEvent {

    /**
     * Valida que todos los componentes estén presentes y que el valor de mercado sea lo convertido más un margen no
     * negativo.
     */
    public CurrencyExchanged {
        Objects.requireNonNull(accountId, "La cuenta del evento es obligatoria");
        Objects.requireNonNull(quoteId, "La cotización del evento es obligatoria");
        Objects.requireNonNull(original, "El importe original del evento es obligatorio");
        Objects.requireNonNull(marketRate, "El tipo de mercado del evento es obligatorio");
        Objects.requireNonNull(appliedRate, "El tipo aplicado del evento es obligatorio");
        Objects.requireNonNull(marketValue, "El valor de mercado del evento es obligatorio");
        Objects.requireNonNull(converted, "El importe convertido del evento es obligatorio");
        Objects.requireNonNull(marginEarned, "El margen del evento es obligatorio");
        Objects.requireNonNull(occurredOn, "El instante del evento es obligatorio");
        if (marginEarned.isNegative() || !converted.add(marginEarned).equals(marketValue)) {
            throw new IllegalArgumentException(
                    "El valor de mercado %s debe ser lo convertido %s más un margen no negativo %s"
                            .formatted(marketValue, converted, marginEarned));
        }
    }
}
