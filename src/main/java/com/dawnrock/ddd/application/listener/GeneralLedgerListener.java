package com.dawnrock.ddd.application.listener;

import org.springframework.context.event.EventListener;

import com.dawnrock.ddd.application.GeneralLedgerService;
import com.dawnrock.ddd.domain.model.CurrencyExchanged;
import com.dawnrock.ddd.domain.model.MoneyDeposited;
import com.dawnrock.ddd.domain.model.MoneyWithdrawn;

/**
 * Asienta en el libro mayor (#259) los ingresos, las retiradas y los cambios de divisa que entrega el relé del outbox.
 * Se une a su transacción: si asentar falla, la entrega se deshace y se reintenta, y el asiento ya hecho de un evento
 * entregado dos veces no se duplica. La declara {@code config.GeneralLedgerConfiguration} y conserva
 * {@code @EventListener}, como {@link AuditLogListener}.
 */
public class GeneralLedgerListener {

    private final GeneralLedgerService ledger;

    public GeneralLedgerListener(GeneralLedgerService ledger) {
        this.ledger = ledger;
    }

    @EventListener
    public void on(MoneyDeposited event) {
        ledger.book(event);
    }

    @EventListener
    public void on(MoneyWithdrawn event) {
        ledger.book(event);
    }

    @EventListener
    public void on(CurrencyExchanged event) {
        ledger.book(event);
    }
}
