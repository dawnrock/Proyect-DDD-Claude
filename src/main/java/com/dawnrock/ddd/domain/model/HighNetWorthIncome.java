package com.dawnrock.ddd.domain.model;

import java.util.Objects;
import java.util.Optional;

/**
 * Umbral de ingresos anuales verificados con el que un titular es de alto patrimonio (R20): por encima de
 * {@code 100.000,00 €}. Con ingresos menores, iguales al umbral o sin verificar, no lo es. Lo comparten la apertura de
 * la cuenta ({@link CheckingAccountFactory}) y la revisión del segmento.
 */
public final class HighNetWorthIncome {

    private static final MonetaryAmount THRESHOLD = MonetaryAmount.euros("100000.00");

    private HighNetWorthIncome() {
    }

    /**
     * Indica si los ingresos verificados superan el umbral de alto patrimonio (R20).
     * Sin ingresos verificados, no lo superan.
     *
     * @param verifiedAnnualIncome ingresos anuales verificados, o vacío si no se han podido verificar
     * @return {@code true} si los ingresos superan los 100.000,00 €
     */
    public static boolean isMetBy(Optional<MonetaryAmount> verifiedAnnualIncome) {
        return Objects.requireNonNull(verifiedAnnualIncome, "Los ingresos verificados son obligatorios")
                .map(income -> THRESHOLD.isLessThan(income))
                .orElse(false);
    }
}
