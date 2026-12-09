package com.dawnrock.ddd.domain.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Currency;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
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
     * @param amountOut    en esa divisa: retiradas (la del libro); salidas de la posición en divisa por asientos manuales
     *                     (otra)
     * @param ledgerValue  en la divisa del libro: {@code amountIn − amountOut} (la del libro) o el valor al tipo de
     *                     mercado de los cambios (otra)
     * @param marginEarned en la divisa del libro: margen ganado en los cambios; cero en la del libro
     * @param operations   número de asientos de esa divisa; un asiento manual o una anulación cuenta en la fila de su primera
     *                     línea de posición en divisa, o en la del libro si no tiene ninguna; una revalorización, en la
     *                     de su divisa
     * @param revaluation  en la divisa del libro: lo acumulado por las revalorizaciones de esa divisa (ganancias menos
     *                     pérdidas, con signo); ya está dentro de {@code ledgerValue}; cero en la del libro
     * @param lastRevaluationRate tipo de la última revalorización (la de la fecha más reciente); vacío si no se ha revalorizado
     * @param lastRevaluationDate fecha de ese tipo; vacía si no se ha revalorizado
     */
    public record CurrencyTotals(Currency currency, MonetaryAmount amountIn, MonetaryAmount amountOut,
                                 MonetaryAmount ledgerValue, MonetaryAmount marginEarned, long operations,
                                 MonetaryAmount revaluation, Optional<BigDecimal> lastRevaluationRate,
                                 Optional<LocalDate> lastRevaluationDate) {

        /**
         * El saldo de la posición en esa divisa: lo que entró menos lo que salió (#261: lo que se revaloriza).
         *
         * @return saldo de la posición, en su divisa
         */
        public MonetaryAmount foreignBalance() {
            return amountIn.subtract(amountOut);
        }
    }

    /** Comprueba que ningún componente es nulo y guarda copias inmutables de las filas y de los saldos. */
    public GeneralLedgerReport {
        currencies = List.copyOf(Objects.requireNonNull(currencies, "Las filas del informe son obligatorias"));
        balances = Map.copyOf(new EnumMap<>(Objects.requireNonNull(balances, "Los saldos del informe son obligatorios")));
        Objects.requireNonNull(debits, "El debe del informe es obligatorio");
        Objects.requireNonNull(credits, "El haber del informe es obligatorio");
    }

    /**
     * Pliega los asientos en el informe del libro mayor.
     *
     * @param entries asientos del libro mayor que se pliegan
     * @return el informe con los totales, saldos y número de asientos de esos asientos
     */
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
            addToBalances(balances, entry);
            addToRows(euro, foreign, entry);
        }
        List<CurrencyTotals> rows = new ArrayList<>();
        if (euro.hasOperations()) {
            rows.add(euro.toRow());
        }
        foreign.values().forEach(totals -> rows.add(totals.toRow()));
        return new GeneralLedgerReport(rows, balances, debits, credits, entries.size());
    }

    private static void addToBalances(Map<LedgerAccount, MonetaryAmount> balances, JournalEntry entry) {
        for (JournalLine line : entry.lines()) {
            boolean increases = (line.side() == EntrySide.DEBIT) == line.account().isDebitNormal();
            balances.merge(line.account(), increases ? line.amount() : MonetaryAmount.zero(LEDGER).subtract(line.amount()),
                    MonetaryAmount::add);
        }
    }

    private static void addToRows(Totals euro, Map<Currency, Totals> foreign, JournalEntry entry) {
        switch (entry.source().kind()) {
            case DEPOSIT -> {
                euro.addIn(entry.debits(), entry.debits());
                euro.count();
            }
            case WITHDRAWAL -> {
                euro.addOut(entry.debits());
                euro.count();
            }
            case CURRENCY_EXCHANGE -> addExchange(foreign, entry);
            case MANUAL, REVERSAL -> addManual(euro, foreign, entry);
            case REVALUATION -> addRevaluation(foreign, entry);
        }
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
        totals.count();
        totals.margin = totals.margin.add(margin);
    }

    /**
     * Una revalorización (#261): mueve el valor en euros de su divisa (la línea de la posición: el debe suma, el haber
     * resta) sin tocar lo recibido ni lo pagado en divisa, y recuerda su tipo si es el más reciente.
     */
    private static void addRevaluation(Map<Currency, Totals> foreign, JournalEntry entry) {
        Revaluation revaluation = entry.revaluation().orElseThrow(() -> new IllegalStateException(
                "El asiento de revalorización %s no guarda su revalorización".formatted(entry.id())));
        JournalLine position = entry.lines().stream()
                .filter(line -> line.account() == LedgerAccount.FOREIGN_CURRENCY_POSITION)
                .findFirst()
                .orElseThrow(() -> new IllegalStateException(
                        "El asiento de revalorización %s no tiene posición en divisa".formatted(entry.id())));
        MonetaryAmount difference = position.side() == EntrySide.DEBIT
                ? position.amount() : MonetaryAmount.zero(LEDGER).subtract(position.amount());
        foreign.computeIfAbsent(revaluation.currency(), Totals::new).addRevaluation(difference, revaluation);
    }

    /**
     * Un asiento manual o una anulación (#260): cada línea de la posición en divisa mueve la fila de su divisa (el debe
     * entra, el haber sale) y el asiento cuenta como una operación en la fila de su primera línea de posición, o en la del
     * euro si no tiene ninguna.
     */
    private static void addManual(Totals euro, Map<Currency, Totals> foreign, JournalEntry entry) {
        Totals counted = euro;
        boolean first = true;
        for (JournalLine line : entry.lines()) {
            if (line.account() != LedgerAccount.FOREIGN_CURRENCY_POSITION) {
                continue;
            }
            MonetaryAmount original = line.foreignAmount().orElseThrow(() -> new IllegalStateException(
                    "La posición en divisa del asiento %s no guarda el importe original".formatted(entry.id())));
            Totals totals = foreign.computeIfAbsent(original.currency(), Totals::new);
            if (line.side() == EntrySide.DEBIT) {
                totals.addIn(original, line.amount());
            } else {
                totals.addOut(original, line.amount());
            }
            if (first) {
                counted = totals;
                first = false;
            }
        }
        counted.count();
    }

    /**
     * El saldo de una cuenta contable.
     *
     * @param account cuenta contable cuyo saldo se pide
     * @return saldo de esa cuenta, en euros (la divisa del libro)
     */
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
        private MonetaryAmount revaluation = MonetaryAmount.zero(LEDGER);
        private Optional<Revaluation> last = Optional.empty();

        Totals(Currency currency) {
            this.currency = currency;
            this.in = MonetaryAmount.zero(currency);
            this.out = MonetaryAmount.zero(currency);
        }

        void count() {
            operations++;
        }

        /** Una revalorización cambia el valor en euros, no el importe en divisa; el último tipo es el de la fecha más reciente. */
        void addRevaluation(MonetaryAmount difference, Revaluation done) {
            value = value.add(difference);
            revaluation = revaluation.add(difference);
            if (last.isEmpty() || !done.rateDate().isBefore(last.get().rateDate())) {
                last = Optional.of(done);
            }
            count();
        }

        boolean hasOperations() {
            return operations > 0;
        }

        void addIn(MonetaryAmount received, MonetaryAmount valueInLedger) {
            in = in.add(received);
            value = value.add(valueInLedger);
        }

        /** Sale de la divisa del libro (una retirada). */
        void addOut(MonetaryAmount withdrawn) {
            addOut(withdrawn, withdrawn);
        }

        /** Sale de una divisa extranjera (el haber de una línea manual de la posición en divisa). */
        void addOut(MonetaryAmount paid, MonetaryAmount valueInLedger) {
            out = out.add(paid);
            value = value.subtract(valueInLedger);
        }

        CurrencyTotals toRow() {
            return new CurrencyTotals(currency, in, out, value, margin, operations, revaluation,
                    last.map(Revaluation::rate), last.map(Revaluation::rateDate));
        }
    }
}
