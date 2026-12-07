package com.dawnrock.ddd.domain.model;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Currency;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/**
 * El libro mayor plegado (#259): los totales por divisa, el saldo de cada cuenta contable y el total del libro, todo
 * calculado a partir de los asientos y en el dominio, para que los totales se prueben sin base de datos. Es un objeto de
 * valor.
 *
 * <p>El saldo de una cuenta aumenta con el debe si es de activo y con el haber si es de pasivo o de ingreso. La fila de
 * la divisa del libro (el euro) suma los ingresos y las retiradas; la de cada divisa extranjera, lo recibido en los
 * cambios, su valor al tipo de mercado y el margen ganado (R39, R40).
 *
 * @param currencies filas por divisa: primero la del libro (si hay ingresos o retiradas) y después las demás por código
 * @param balances   saldo de cada cuenta contable
 * @param debits     suma del debe de todos los asientos
 * @param credits    suma del haber de todos los asientos
 * @param entries    número de asientos
 */
public record GeneralLedgerReport(List<CurrencyTotals> currencies, Map<LedgerAccount, MonetaryAmount> balances,
                                  MonetaryAmount debits, MonetaryAmount credits, long entries) {

    private static final Currency LEDGER = JournalLine.LEDGER_CURRENCY;

    /**
     * Totales de una divisa.
     *
     * @param currency     la divisa
     * @param amountIn     en esa divisa: ingresos (la del libro) o lo recibido en los cambios (otra)
     * @param amountOut    en esa divisa: retiradas (la del libro); cero en otra
     * @param ledgerValue  en la divisa del libro: {@code amountIn − amountOut} (la del libro) o el valor al tipo de
     *                     mercado de los cambios (otra)
     * @param marginEarned en la divisa del libro: margen ganado en los cambios; cero en la del libro
     * @param operations   número de asientos de esa divisa
     */
    public record CurrencyTotals(Currency currency, MonetaryAmount amountIn, MonetaryAmount amountOut,
                                 MonetaryAmount ledgerValue, MonetaryAmount marginEarned, long operations) {
    }

    public GeneralLedgerReport {
        currencies = List.copyOf(Objects.requireNonNull(currencies, "Las filas del informe son obligatorias"));
        balances = Map.copyOf(new EnumMap<>(Objects.requireNonNull(balances, "Los saldos del informe son obligatorios")));
        Objects.requireNonNull(debits, "El debe del informe es obligatorio");
        Objects.requireNonNull(credits, "El haber del informe es obligatorio");
    }

    /** Pliega los asientos en el informe del libro mayor. */
    public static GeneralLedgerReport of(Collection<JournalEntry> entries) {
        Objects.requireNonNull(entries, "Los asientos son obligatorios");
        Map<LedgerAccount, MonetaryAmount> balances = new EnumMap<>(LedgerAccount.class);
        for (LedgerAccount account : LedgerAccount.values()) {
            balances.put(account, MonetaryAmount.zero(LEDGER));
        }
        Totals euro = new Totals(LEDGER);
        Map<Currency, Totals> foreign = new TreeMap<>(Comparator.comparing(Currency::getCurrencyCode));
        MonetaryAmount debits = MonetaryAmount.zero(LEDGER);
        MonetaryAmount credits = MonetaryAmount.zero(LEDGER);
        for (JournalEntry entry : entries) {
            debits = debits.add(entry.debits());
            credits = credits.add(entry.credits());
            for (JournalLine line : entry.lines()) {
                MonetaryAmount signed = line.amount();
                boolean increases = (line.side() == EntrySide.DEBIT) == line.account().isDebitNormal();
                balances.merge(line.account(), increases ? signed : MonetaryAmount.zero(LEDGER).subtract(signed),
                        MonetaryAmount::add);
            }
            switch (entry.source().kind()) {
                case DEPOSIT -> euro.addIn(entry.debits(), entry.debits());
                case WITHDRAWAL -> euro.addOut(entry.debits());
                case CURRENCY_EXCHANGE -> addExchange(foreign, entry);
            }
        }
        List<CurrencyTotals> rows = new ArrayList<>();
        if (euro.operations > 0) {
            rows.add(euro.toRow());
        }
        foreign.values().forEach(totals -> rows.add(totals.toRow()));
        return new GeneralLedgerReport(rows, balances, debits, credits, entries.size());
    }

    private static void addExchange(Map<Currency, Totals> foreign, JournalEntry entry) {
        JournalLine position = entry.lines().stream()
                .filter(line -> line.account() == LedgerAccount.FOREIGN_CURRENCY_POSITION)
                .findFirst()
                .orElseThrow(() -> new IllegalStateException(
                        "El asiento del cambio %s no tiene posición en divisa".formatted(entry.id())));
        MonetaryAmount original = position.foreignAmount().orElseThrow(() -> new IllegalStateException(
                "La posición en divisa del asiento %s no guarda el importe original".formatted(entry.id())));
        MonetaryAmount margin = entry.lines().stream()
                .filter(line -> line.account() == LedgerAccount.FX_INCOME)
                .map(JournalLine::amount)
                .reduce(MonetaryAmount.zero(LEDGER), MonetaryAmount::add);
        Totals totals = foreign.computeIfAbsent(original.currency(), Totals::new);
        totals.addIn(original, position.amount());
        totals.margin = totals.margin.add(margin);
    }

    /** El saldo de una cuenta contable. */
    public MonetaryAmount balance(LedgerAccount account) {
        return balances.get(Objects.requireNonNull(account, "La cuenta contable es obligatoria"));
    }

    /** Acumulador de una fila mientras se pliegan los asientos. */
    private static final class Totals {
        private final Currency currency;
        private MonetaryAmount in;
        private MonetaryAmount out;
        private MonetaryAmount value = MonetaryAmount.zero(LEDGER);
        private MonetaryAmount margin = MonetaryAmount.zero(LEDGER);
        private long operations;

        Totals(Currency currency) {
            this.currency = currency;
            this.in = MonetaryAmount.zero(currency);
            this.out = MonetaryAmount.zero(currency);
        }

        void addIn(MonetaryAmount received, MonetaryAmount valueInLedger) {
            in = in.add(received);
            value = value.add(valueInLedger);
            operations++;
        }

        void addOut(MonetaryAmount withdrawn) {
            out = out.add(withdrawn);
            value = value.subtract(withdrawn);
            operations++;
        }

        CurrencyTotals toRow() {
            return new CurrencyTotals(currency, in, out, value, margin, operations);
        }
    }
}
