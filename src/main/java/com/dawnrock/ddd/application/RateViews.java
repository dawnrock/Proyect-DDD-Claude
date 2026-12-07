package com.dawnrock.ddd.application;

import java.math.BigDecimal;

/** Cómo se enseña un tipo de cambio en las vistas (#261): sin los ceros finales que el almacén le añade, y con dos decimales como mínimo. */
final class RateViews {

    private static final int MIN_DECIMALS = 2;

    private RateViews() {
    }

    /** {@code 1.190000000000} se enseña {@code 1.19}; {@code 2} se enseña {@code 2.00}. */
    static BigDecimal plain(BigDecimal rate) {
        BigDecimal stripped = rate.stripTrailingZeros();
        return stripped.scale() < MIN_DECIMALS ? stripped.setScale(MIN_DECIMALS) : stripped;
    }
}
