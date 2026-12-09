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

    /**
     * Crea el listener que asienta los movimientos en el libro mayor.
     *
     * @param ledger el servicio que asienta los movimientos
     */
    public GeneralLedgerListener(GeneralLedgerService ledger) {
        this.ledger = ledger;
    }

    /**
     * Asienta en el libro mayor un ingreso aprobado.
     *
     * @param event el ingreso que se asienta
     */
    @EventListener
    public void on(MoneyDeposited event) {
        ledger.book(event);
    }

    /**
     * Asienta en el libro mayor una retirada aprobada.
     *
     * @param event la retirada que se asienta
     */
    @EventListener
    public void on(MoneyWithdrawn event) {
        ledger.book(event);
    }

    /**
     * Asienta en el libro mayor un cambio de divisa.
     *
     * @param event el cambio de divisa que se asienta
     */
    @EventListener
    public void on(CurrencyExchanged event) {
        ledger.book(event);
    }
}
