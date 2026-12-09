package com.dawnrock.ddd.application;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.Comparator;
import java.util.Currency;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

import lombok.extern.slf4j.Slf4j;

import com.dawnrock.ddd.domain.model.AlreadyRevaluedException;
import com.dawnrock.ddd.domain.model.EntrySide;
import com.dawnrock.ddd.domain.model.ExchangeRate;
import com.dawnrock.ddd.domain.model.ExchangeRateProvider;
import com.dawnrock.ddd.domain.model.GeneralLedgerReport;
import com.dawnrock.ddd.domain.model.JournalEntry;
import com.dawnrock.ddd.domain.model.JournalEntryRepository;
import com.dawnrock.ddd.domain.model.JournalLine;
import com.dawnrock.ddd.domain.model.LedgerAccount;
import com.dawnrock.ddd.domain.model.MonetaryAmount;
import com.dawnrock.ddd.domain.model.Revaluation;

/**
 * Revaloriza la posición en divisa al tipo del día (#261, R45, R46): para cada divisa extranjera con posición, asienta
 * la diferencia entre su saldo en divisa al tipo de hoy y lo que vale en el libro. Las reglas (la diferencia, la forma del
 * asiento, la fuente por divisa y fecha del tipo) están en {@link JournalEntry#forRevaluation} y {@link Revaluation}; el
 * servicio pide los tipos, carga, llama y guarda. Contrato: {@code docs/contracts/fx-position-revaluation.md}. Sin
 * anotaciones de Spring: lo construye {@code config}.
 *
 * <p>Primero pide todos los tipos, fuera de cualquier unidad de trabajo (ADR 0032: el cerrojo global no se mantiene
 * mientras el proveedor responde); si alguno no está disponible no asienta nada. Después asienta una divisa por unidad de
 * trabajo, releyendo el libro dentro de ella: lo que pasó mientras el proveedor respondía ya cuenta.
 */
@Slf4j
public class RevaluationService implements RevaluationCommands {

    private static final BigDecimal NO_DIFFERENCE = new BigDecimal("0.00");

    private final JournalEntryRepository journal;
    private final ExchangeRateProvider rates;
    private final UnitOfWork unitOfWork;
    private final Clock clock;

    /**
     * Recibe sus colaboradores ya construidos: los entrega {@code config.GeneralLedgerConfiguration}.
     *
     * @param journal    repositorio del libro mayor, para leer y guardar los asientos
     * @param rates      proveedor de los tipos de cambio del día
     * @param unitOfWork unidad de trabajo en la que se asienta cada divisa
     * @param clock      reloj del que sale el instante de cada asiento
     */
    public RevaluationService(JournalEntryRepository journal, ExchangeRateProvider rates, UnitOfWork unitOfWork,
                              Clock clock) {
        this.journal = journal;
        this.rates = rates;
        this.unitOfWork = unitOfWork;
        this.clock = clock;
    }

    @Override
    public RevaluationResult revalue(Caller caller) {
        if (!caller.admin()) {
            throw ForbiddenOperationException.revalue();
        }
        List<Currency> positions = unitOfWork.execute(this::foreignPositions);
        // Todos los tipos antes de asentar nada: si el proveedor falla, la excepción sale sin haber asentado ninguno
        Map<Currency, Optional<ExchangeRate>> asked = new TreeMap<>(
                Comparator.comparing(Currency::getCurrencyCode));
        for (Currency currency : positions) {
            asked.put(currency, rates.currentRate(currency, JournalLine.LEDGER_CURRENCY));
        }
        List<CurrencyRevaluation> done = asked.entrySet().stream()
                .map(entry -> entry.getValue().map(this::revalue).orElseGet(() -> noRate(entry.getKey())))
                .toList();
        RevaluationResult result = new RevaluationResult(done);
        log.info("Auditoría · revalorización · por {} · {} divisas · {} asentadas", caller.username(), done.size(),
                result.booked());
        return result;
    }

    /** Las divisas extranjeras con saldo en divisa o valor asentado: lo que hay que revalorizar. */
    private List<Currency> foreignPositions() {
        return GeneralLedgerReport.of(journal.findAll()).currencies().stream()
                .filter(row -> !JournalLine.LEDGER_CURRENCY.equals(row.currency()))
                .filter(row -> row.foreignBalance().amount().signum() != 0 || row.ledgerValue().amount().signum() != 0)
                .map(GeneralLedgerReport.CurrencyTotals::currency)
                .toList();
    }

    private static CurrencyRevaluation noRate(Currency currency) {
        return new CurrencyRevaluation(currency.getCurrencyCode(), Optional.empty(), Optional.empty(), NO_DIFFERENCE,
                CurrencyRevaluation.NO_RATE);
    }

    /** Asienta la diferencia de una divisa en su propia unidad de trabajo. */
    private CurrencyRevaluation revalue(ExchangeRate rate) {
        Revaluation revaluation = Revaluation.of(rate);
        try {
            return unitOfWork.execute(() -> bookOnce(revaluation));
        } catch (AlreadyRevaluedException raced) {
            // Otra pasada ganó la carrera al guardar (el índice único de la fuente): no se asienta dos veces (R46)
            return view(revaluation, NO_DIFFERENCE, CurrencyRevaluation.ALREADY_REVALUED);
        }
    }

    private CurrencyRevaluation bookOnce(Revaluation revaluation) {
        if (journal.existsFor(revaluation.source())) {
            return view(revaluation, NO_DIFFERENCE, CurrencyRevaluation.ALREADY_REVALUED);
        }
        GeneralLedgerReport report = GeneralLedgerReport.of(journal.findAll());
        MonetaryAmount balance = MonetaryAmount.zero(revaluation.currency());
        MonetaryAmount booked = MonetaryAmount.zero(JournalLine.LEDGER_CURRENCY);
        for (GeneralLedgerReport.CurrencyTotals row : report.currencies()) {
            if (row.currency().equals(revaluation.currency())) {
                balance = row.foreignBalance();
                booked = row.ledgerValue();
            }
        }
        Optional<JournalEntry> entry = JournalEntry.forRevaluation(revaluation, balance, booked, clock.instant());
        if (entry.isEmpty()) {
            return view(revaluation, NO_DIFFERENCE, CurrencyRevaluation.UNCHANGED);
        }
        journal.save(entry.get());
        return view(revaluation, difference(entry.get()), CurrencyRevaluation.BOOKED);
    }

    /** Lo que sube (positivo) o baja (negativo) la posición: su línea al debe es una ganancia, y al haber, una pérdida. */
    private static BigDecimal difference(JournalEntry entry) {
        return entry.lines().stream()
                .filter(line -> line.account() == LedgerAccount.FOREIGN_CURRENCY_POSITION)
                .map(line -> line.side() == EntrySide.DEBIT ? line.amount().amount() : line.amount().amount().negate())
                .findFirst()
                .orElseThrow(() -> new IllegalStateException(
                        "El asiento de revalorización %s no tiene posición en divisa".formatted(entry.id())));
    }

    private static CurrencyRevaluation view(Revaluation revaluation, BigDecimal difference, String status) {
        return new CurrencyRevaluation(revaluation.currency().getCurrencyCode(),
                Optional.of(RateViews.plain(revaluation.rate())), Optional.of(revaluation.rateDate()), difference, status);
    }
}
