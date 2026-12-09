package com.dawnrock.ddd.application;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Un movimiento de la cuenta, tal como lo ve la presentación.
 *
 * @param id                       identificador del movimiento
 * @param type                     {@code DEPOSIT} o {@code WITHDRAWAL}
 * @param amount                   importe del movimiento
 * @param currency                 divisa del movimiento
 * @param occurredOn               instante del movimiento
 * @param status                  {@code PENDING}, {@code APPROVED} o {@code REJECTED}
 * @param counterpartAccountNumber IBAN normalizado de la otra cuenta si el movimiento forma parte de una transferencia
 *                                 (también si se rechazó): la de destino en la retirada del origen y la de origen en el
 *                                 ingreso del destino. Vacío en los demás (#72)
 * @param conversion               el cambio de divisa si el movimiento es un ingreso convertido (#257, R37): importe y
 *                                 divisa de origen y tipo aplicado; {@code amount} y {@code currency} son siempre los de
 *                                 la cuenta. Vacío en los demás
 */
public record TransactionSummary(UUID id, String type, BigDecimal amount, String currency, Instant occurredOn,
                                 String status, Optional<String> counterpartAccountNumber,
                                 Optional<ConversionSummary> conversion) {

    /** Valida que todos los componentes estén presentes. */
    public TransactionSummary {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(amount, "amount");
        Objects.requireNonNull(currency, "currency");
        Objects.requireNonNull(occurredOn, "occurredOn");
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(counterpartAccountNumber, "counterpartAccountNumber");
        Objects.requireNonNull(conversion, "conversion");
    }

    /**
     * Un movimiento que no es de una transferencia: sin cuenta de contrapartida.
     *
     * @param id         identificador del movimiento
     * @param type       {@code DEPOSIT} o {@code WITHDRAWAL}
     * @param amount     importe del movimiento
     * @param currency   divisa del movimiento
     * @param occurredOn instante del movimiento
     * @param status     {@code PENDING}, {@code APPROVED} o {@code REJECTED}
     * @return el movimiento, sin cuenta de contrapartida ni conversión
     */
    public static TransactionSummary of(UUID id, String type, BigDecimal amount, String currency, Instant occurredOn,
                                        String status) {
        return new TransactionSummary(id, type, amount, currency, occurredOn, status, Optional.empty(),
                Optional.empty());
    }

    /**
     * Si el movimiento se aprobó. Los adaptadores lo usan en vez de comparar el texto del estado (#82).
     *
     * @return {@code true} si el estado es {@code APPROVED}
     */
    public boolean approved() {
        return "APPROVED".equals(status);
    }

    /**
     * Si el movimiento se rechazó.
     *
     * @return {@code true} si el estado es {@code REJECTED}
     */
    public boolean rejected() {
        return "REJECTED".equals(status);
    }
}
