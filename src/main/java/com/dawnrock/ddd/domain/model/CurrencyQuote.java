package com.dawnrock.ddd.domain.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Cotización de un cambio de divisa (#257): el banco lee el tipo de mercado, le aplica su margen y fija una caducidad.
 * Es su propio agregado: nace antes del ingreso y puede caducar sin usarse. Se usa como mucho una vez ({@link #redeem}).
 * Reglas: R34 (el margen del banco sobre el tipo de mercado), R35 (caducada no se canjea), R36 (una vez y en la cuenta
 * para la que se emitió).
 *
 * <p>El tipo aplicado es {@code tipo de mercado × (1 − margen)}, redondeado antes a 8 decimales con HALF_DOWN (nunca a
 * favor del cliente) y el importe convertido, {@code original × tipo aplicado}, a los decimales de la divisa de la cuenta
 * con HALF_UP (R12): las cifras que ve el cliente cuadran. La divisa de la cuenta es la de destino del tipo de mercado.
 * La igualdad es por id.
 */
public final class CurrencyQuote {

    /** Decimales del tipo aplicado. */
    static final int RATE_DIGITS = 8;

    private final UUID id;
    private final UUID accountId;
    private final MonetaryAmount originalAmount;
    private final ExchangeRate marketRate;
    private final BigDecimal margin;
    private final BigDecimal appliedRate;
    private final MonetaryAmount convertedAmount;
    private final Instant quotedAt;
    private final Instant expiresAt;
    private final List<DomainEvent> domainEvents = new ArrayList<>();
    private boolean redeemed;

    private CurrencyQuote(UUID id, UUID accountId, MonetaryAmount originalAmount, ExchangeRate marketRate,
                          BigDecimal margin, Instant quotedAt, Instant expiresAt) {
        this.id = id;
        this.accountId = Objects.requireNonNull(accountId, "La cuenta de la cotización es obligatoria");
        this.originalAmount = Objects.requireNonNull(originalAmount, "El importe de la cotización es obligatorio");
        this.marketRate = Objects.requireNonNull(marketRate, "El tipo de mercado es obligatorio");
        this.margin = Objects.requireNonNull(margin, "El margen es obligatorio");
        this.quotedAt = Objects.requireNonNull(quotedAt, "El instante de la cotización es obligatorio");
        this.expiresAt = Objects.requireNonNull(expiresAt, "La caducidad de la cotización es obligatoria");
        if (margin.signum() < 0 || margin.compareTo(BigDecimal.ONE) >= 0) {
            throw new IllegalArgumentException("El margen debe ser una fracción desde 0 hasta menos de 1: " + margin);
        }
        if (!originalAmount.isPositive()) {
            throw new InvalidValueException("error.amount.not-positive",
                    "El importe de la operación debe ser positivo: {0}", originalAmount.toString());
        }
        this.appliedRate = marketRate.rate().multiply(BigDecimal.ONE.subtract(margin))
                .setScale(RATE_DIGITS, RoundingMode.HALF_DOWN);
        this.convertedAmount = new ExchangeRate(marketRate.from(), marketRate.to(), appliedRate, marketRate.date())
                .convert(originalAmount);
        if (!convertedAmount.isPositive()) {
            throw new QuoteAmountTooSmallException(originalAmount, convertedAmount);
        }
    }

    /**
     * Emite una cotización a {@code now}, válida durante {@code validity}.
     *
     * @param original   importe en la divisa de origen
     * @param marketRate tipo de mercado del proveedor, de la divisa del importe a la de la cuenta
     * @param margin     margen del banco como fracción ({@code 0.005} es un 0,5 %)
     * @throws CurrencyMismatchException    si el importe no está en la divisa de origen del tipo (R33)
     * @throws QuoteAmountTooSmallException si el importe convertido se queda en cero (R34)
     */
    public static CurrencyQuote issue(UUID accountId, MonetaryAmount original, ExchangeRate marketRate,
                                      BigDecimal margin, Instant now, Duration validity) {
        Objects.requireNonNull(original, "El importe de la cotización es obligatorio");
        Objects.requireNonNull(marketRate, "El tipo de mercado es obligatorio");
        Objects.requireNonNull(now, "El instante de la cotización es obligatorio");
        Objects.requireNonNull(validity, "La validez de la cotización es obligatoria");
        if (validity.isZero() || validity.isNegative()) {
            throw new IllegalArgumentException("La validez de la cotización debe ser positiva: " + validity);
        }
        if (!marketRate.from().equals(original.currency())) {
            throw new CurrencyMismatchException(marketRate.from(), original.currency());
        }
        return new CurrencyQuote(UUID.randomUUID(), accountId, original, marketRate, margin, now, now.plus(validity));
    }

    /**
     * Reconstruye una cotización ya guardada. Solo la usan los adaptadores de persistencia: no emite nada, pero
     * comprueba que lo guardado es coherente (el tipo aplicado y el importe convertido salen del tipo de mercado y del
     * margen, y no caduca antes de emitirse).
     *
     * @throws IllegalStateException si lo guardado no es coherente
     */
    public static CurrencyQuote reconstitute(UUID id, UUID accountId, MonetaryAmount originalAmount,
                                             ExchangeRate marketRate, BigDecimal margin, BigDecimal appliedRate,
                                             MonetaryAmount convertedAmount, Instant quotedAt, Instant expiresAt,
                                             boolean redeemed) {
        Objects.requireNonNull(id, "El id de la cotización es obligatorio");
        Objects.requireNonNull(appliedRate, "El tipo aplicado es obligatorio");
        Objects.requireNonNull(convertedAmount, "El importe convertido es obligatorio");
        CurrencyQuote quote = new CurrencyQuote(id, accountId, originalAmount, marketRate, margin, quotedAt, expiresAt);
        if (quote.appliedRate.compareTo(appliedRate) != 0 || !quote.convertedAmount.equals(convertedAmount)) {
            throw new IllegalStateException(
                    "La cotización guardada %s no cuadra con su tipo de mercado y su margen".formatted(id));
        }
        if (!expiresAt.isAfter(quotedAt)) {
            throw new IllegalStateException("La cotización guardada %s caduca antes de emitirse".formatted(id));
        }
        quote.redeemed = redeemed;
        return quote;
    }

    /**
     * Canjea la cotización en la cuenta {@code accountId} a {@code now}: la marca como usada, registra el
     * {@link CurrencyExchanged} y devuelve el cambio que se ingresa. Una cotización ya usada se rechaza como tal aunque
     * además haya caducado.
     *
     * @throws IllegalArgumentException      si la cotización es de otra cuenta (la aplicación lo trata como inexistente)
     * @throws QuoteAlreadyRedeemedException si ya se usó (R36)
     * @throws QuoteExpiredException         si {@code now} es el instante de caducidad o posterior (R35)
     */
    public CurrencyConversion redeem(UUID accountId, Instant now) {
        Objects.requireNonNull(accountId, "La cuenta del canje es obligatoria");
        Objects.requireNonNull(now, "El instante del canje es obligatorio");
        if (!this.accountId.equals(accountId)) {
            throw new IllegalArgumentException("La cotización %s es de otra cuenta".formatted(id));
        }
        if (redeemed) {
            throw new QuoteAlreadyRedeemedException(id);
        }
        if (!now.isBefore(expiresAt)) {
            throw new QuoteExpiredException(id);
        }
        redeemed = true;
        domainEvents.add(new CurrencyExchanged(accountId, id, originalAmount, marketRate.rate(), appliedRate,
                marketValue(), convertedAmount, marginEarned(), now));
        return new CurrencyConversion(originalAmount, appliedRate, convertedAmount);
    }

    /** Entrega los eventos registrados desde la última recogida y los olvida, para no publicarlos dos veces. */
    public List<DomainEvent> pullDomainEvents() {
        List<DomainEvent> pulled = List.copyOf(domainEvents);
        domainEvents.clear();
        return pulled;
    }

    public UUID id() {
        return id;
    }

    public UUID accountId() {
        return accountId;
    }

    public MonetaryAmount originalAmount() {
        return originalAmount;
    }

    /** El tipo de mercado del proveedor, sin margen; de él salen la divisa de la cuenta y el día del tipo. */
    public ExchangeRate marketRate() {
        return marketRate;
    }

    public BigDecimal margin() {
        return margin;
    }

    public BigDecimal appliedRate() {
        return appliedRate;
    }

    public MonetaryAmount convertedAmount() {
        return convertedAmount;
    }

    /** Lo que valen el importe original al tipo de mercado, redondeado a la divisa de la cuenta (R12). */
    public MonetaryAmount marketValue() {
        return marketRate.convert(originalAmount);
    }

    /**
     * El margen ganado por el banco: el valor de mercado menos el importe convertido (R40). Nunca es negativo, porque el
     * tipo aplicado no supera al de mercado y ambos importes se redondean igual.
     */
    public MonetaryAmount marginEarned() {
        return marketValue().subtract(convertedAmount);
    }

    public Instant quotedAt() {
        return quotedAt;
    }

    /** A partir de este instante la cotización ya no se puede canjear (R35). */
    public Instant expiresAt() {
        return expiresAt;
    }

    public boolean isRedeemed() {
        return redeemed;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof CurrencyQuote that)) {
            return false;
        }
        return id.equals(that.id);
    }

    @Override
    public int hashCode() {
        return id.hashCode();
    }

    @Override
    public String toString() {
        return "Cotización de %s a %s (tipo %s)".formatted(originalAmount, convertedAmount, appliedRate);
    }
}
