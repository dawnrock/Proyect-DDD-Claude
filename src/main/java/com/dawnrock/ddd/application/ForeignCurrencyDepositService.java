package com.dawnrock.ddd.application;

import java.time.Clock;

import com.dawnrock.ddd.domain.model.CheckingAccount;
import com.dawnrock.ddd.domain.model.CheckingAccountRepository;
import com.dawnrock.ddd.domain.model.CurrencyQuote;
import com.dawnrock.ddd.domain.model.CurrencyQuoteFactory;
import com.dawnrock.ddd.domain.model.CurrencyQuoteRepository;
import com.dawnrock.ddd.domain.model.DomainEventPublisher;

/**
 * Casos de uso del ingreso en otra divisa (#257): cotizar y canjear la cotización. Las reglas de negocio (R33 a R37)
 * siguen en {@link CurrencyQuote}, {@link CurrencyQuoteFactory} y {@link CheckingAccount}; el servicio carga, llama y
 * guarda. Contrato: {@code docs/contracts/foreign-currency-deposit.md}.
 *
 * <p>Cada caso de uso recibe quién lo pide ({@link Caller}): una cuenta ajena se trata como inexistente (ADR 0008). Al
 * cotizar, la llamada al proveedor externo queda fuera de la unidad de trabajo: no se retiene el cerrojo ni una
 * transacción mientras se espera a la red. Al ingresar, canjear la cotización y ingresar el importe convertido es una
 * sola unidad (R36): las dos cosas se guardan o ninguna, y los eventos de la cuenta se publican dentro de ella.
 *
 * <p>Implementa {@link ForeignCurrencyDepositCommands}, lo único que conocen los adaptadores de entrada. Sin anotaciones
 * de Spring: lo construye {@code config}.
 */
public class ForeignCurrencyDepositService implements ForeignCurrencyDepositCommands {

    private final CurrencyQuoteRepository quotes;
    private final CurrencyQuoteFactory factory;
    private final Clock clock;
    private final UnitOfWork unitOfWork;
    private final AccountAccess access;

    /** Recibe sus colaboradores ya construidos: los entrega {@code config.DomainConfiguration}. */
    public ForeignCurrencyDepositService(CheckingAccountRepository accounts, AccountOwnershipRepository ownership,
                                         CurrencyQuoteRepository quotes, DomainEventPublisher publisher,
                                         CurrencyQuoteFactory factory, Clock clock, UnitOfWork unitOfWork) {
        this.quotes = quotes;
        this.factory = factory;
        this.clock = clock;
        this.unitOfWork = unitOfWork;
        this.access = new AccountAccess(accounts, ownership);
    }

    @Override
    public CurrencyQuoteSummary quote(Caller caller, QuoteDepositCommand command) {
        CheckingAccount account = unitOfWork.execute(() -> access.loadFor(caller, command.accountId()));
        CurrencyQuote quote = factory.quote(account, AccountViews.toAmount(command.amount(), command.currency()),
                clock.instant());
        unitOfWork.execute(() -> quotes.save(quote));
        return AccountViews.toQuote(quote);
    }

    @Override
    public TransactionSummary deposit(Caller caller, ConvertedDepositCommand command) {
        throw new UnsupportedOperationException("pendiente: T6");
    }
}
