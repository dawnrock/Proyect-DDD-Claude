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

    /**
     * R38 y la forma de su fuente: un ingreso, una retirada o un cambio de divisa, con su cuenta, y una revalorización,
     * sin ella y con su revalorización (R45); ninguno lleva motivo ni autor.
     */
    static void require(JournalSource source, Optional<UUID> customerAccount, List<JournalLine> lines,
                        Optional<String> reason, Optional<String> postedBy, Optional<Revaluation> revaluation) {
        requireItsOwnShape(source, customerAccount, reason, postedBy, revaluation);
        if (lines.size() < 2) {
            throw new IllegalArgumentException("Un asiento tiene al menos dos líneas: " + lines.size());
        }
        if (!JournalLine.total(lines, EntrySide.DEBIT).equals(JournalLine.total(lines, EntrySide.CREDIT))) {
            throw new IllegalArgumentException("El debe %s y el haber %s del asiento deben ser iguales"
                    .formatted(JournalLine.total(lines, EntrySide.DEBIT), JournalLine.total(lines, EntrySide.CREDIT)));
        }
        requireTheShapeOfItsSource(source, lines);
    }

    /** Quién lleva qué: la cuenta del cliente o la revalorización, según la fuente; nunca motivo ni autor. */
    private static void requireItsOwnShape(JournalSource source, Optional<UUID> customerAccount,
                                           Optional<String> reason, Optional<String> postedBy,
                                           Optional<Revaluation> revaluation) {
        boolean revaluing = source.kind() == JournalSource.Kind.REVALUATION;
        if (customerAccount.isPresent() == revaluing || reason.isPresent() || postedBy.isPresent()) {
            throw new IllegalArgumentException(revaluing
                    ? "Un asiento de REVALUATION no lleva cuenta de cliente, motivo ni autor"
                    : "Un asiento de %s lleva la cuenta del cliente y no lleva motivo ni autor".formatted(source.kind()));
        }
        requireItsRevaluation(source, revaluing, revaluation);
    }

    /** Solo una revalorización lleva la suya, y su fuente es la de su divisa y su fecha del tipo (R46). */
    private static void requireItsRevaluation(JournalSource source, boolean revaluing, Optional<Revaluation> revaluation) {
        if (revaluation.isPresent() != revaluing || revaluation.filter(r -> !r.source().equals(source)).isPresent()) {
            throw new IllegalArgumentException(
                    "Un asiento de %s %s revalorización y su fuente es la de su divisa y su fecha del tipo"
                            .formatted(source.kind(), revaluing ? "lleva" : "no lleva"));
        }
    }

    /** Las líneas que corresponden a la fuente: las cuentas, sus lados y dónde va el importe en divisa. */
    private static void requireTheShapeOfItsSource(JournalSource source, List<JournalLine> lines) {
        List<String> shape = lines.stream().map(line -> line.side() + " " + line.account()).sorted().toList();
        if (!expectedShapes(source.kind(), lines.size()).contains(shape)) {
            throw new IllegalArgumentException("Las líneas %s no son las de un asiento de %s"
                    .formatted(shape, source.kind()));
        }
        // Una revalorización cambia el valor en euros de la posición, no lo que hay en divisa: ninguna línea lleva divisa
        boolean foreignAmountsOk = source.kind() == JournalSource.Kind.REVALUATION
                ? lines.stream().noneMatch(line -> line.foreignAmount().isPresent())
                : JournalLine.foreignAmountOnlyOnThePosition(lines);
        if (!foreignAmountsOk) {
            throw new IllegalArgumentException(
                    "Solo la línea de la posición en divisa lleva el importe en divisa, y siempre lo lleva");
        }
    }

    /** Las formas que admite la fuente: una, salvo en una revalorización, que es una ganancia o una pérdida (R45). */
    private static List<List<String>> expectedShapes(JournalSource.Kind kind, int lineCount) {
        return switch (kind) {
            case DEPOSIT -> List.of(List.of("CREDIT CUSTOMER_DEPOSITS", "DEBIT CASH"));
            case WITHDRAWAL -> List.of(List.of("CREDIT CASH", "DEBIT CUSTOMER_DEPOSITS"));
            case CURRENCY_EXCHANGE -> List.of(lineCount == 2
                    ? List.of("CREDIT CASH", "DEBIT FOREIGN_CURRENCY_POSITION")
                    : List.of("CREDIT CASH", "CREDIT FX_INCOME", "DEBIT FOREIGN_CURRENCY_POSITION"));
            case REVALUATION -> List.of(
                    List.of("CREDIT UNREALIZED_FX_GAINS", "DEBIT FOREIGN_CURRENCY_POSITION"),
                    List.of("CREDIT FOREIGN_CURRENCY_POSITION", "DEBIT UNREALIZED_FX_LOSSES"));
            case MANUAL, REVERSAL -> throw new IllegalStateException("Las líneas de un asiento manual son libres");
        };
    }
}
