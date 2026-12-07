package com.dawnrock.ddd.domain.model;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * R38 y la forma de su fuente en los asientos de los sucesos del banco (#259), fuera de {@link JournalEntry} para que el
 * agregado quede corto. Un incumplimiento es una {@code IllegalArgumentException}: lo producen los eventos del propio
 * sistema, no el usuario.
 */
final class AutomaticEntryRules {

    private AutomaticEntryRules() {
    }

    /** R38 y la forma de su fuente: un ingreso, una retirada o un cambio de divisa, con su cuenta y sin motivo ni autor. */
    static void require(JournalSource source, Optional<UUID> customerAccount, List<JournalLine> lines,
                                        Optional<String> reason, Optional<String> postedBy) {
        if (customerAccount.isEmpty() || reason.isPresent() || postedBy.isPresent()) {
            throw new IllegalArgumentException(
                    "Un asiento de %s lleva la cuenta del cliente y no lleva motivo ni autor".formatted(source.kind()));
        }
        if (lines.size() < 2) {
            throw new IllegalArgumentException("Un asiento tiene al menos dos líneas: " + lines.size());
        }
        if (!JournalLine.total(lines, EntrySide.DEBIT).equals(JournalLine.total(lines, EntrySide.CREDIT))) {
            throw new IllegalArgumentException("El debe %s y el haber %s del asiento deben ser iguales"
                    .formatted(JournalLine.total(lines, EntrySide.DEBIT), JournalLine.total(lines, EntrySide.CREDIT)));
        }
        requireTheShapeOfItsSource(source, lines);
    }

    /** Las líneas que corresponden a la fuente: las cuentas, sus lados y dónde va el importe en divisa. */
    private static void requireTheShapeOfItsSource(JournalSource source, List<JournalLine> lines) {
        List<String> shape = lines.stream().map(line -> line.side() + " " + line.account()).sorted().toList();
        if (!shape.equals(expectedShape(source.kind(), lines.size()))) {
            throw new IllegalArgumentException("Las líneas %s no son las de un asiento de %s"
                    .formatted(shape, source.kind()));
        }
        if (!JournalLine.foreignAmountOnlyOnThePosition(lines)) {
            throw new IllegalArgumentException(
                    "Solo la línea de la posición en divisa lleva el importe en divisa, y siempre lo lleva");
        }
    }

    private static List<String> expectedShape(JournalSource.Kind kind, int lineCount) {
        return switch (kind) {
            case DEPOSIT -> List.of("CREDIT CUSTOMER_DEPOSITS", "DEBIT CASH");
            case WITHDRAWAL -> List.of("CREDIT CASH", "DEBIT CUSTOMER_DEPOSITS");
            case CURRENCY_EXCHANGE -> lineCount == 2
                    ? List.of("CREDIT CASH", "DEBIT FOREIGN_CURRENCY_POSITION")
                    : List.of("CREDIT CASH", "CREDIT FX_INCOME", "DEBIT FOREIGN_CURRENCY_POSITION");
            case MANUAL, REVERSAL -> throw new IllegalStateException("Las líneas de un asiento manual son libres");
        };
    }
}
