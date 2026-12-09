package com.dawnrock.ddd.domain.service;

import java.util.Currency;

import com.dawnrock.ddd.domain.model.CheckingAccount;
import com.dawnrock.ddd.domain.model.CurrencyMismatchException;
import com.dawnrock.ddd.domain.model.MonetaryAmount;
import com.dawnrock.ddd.domain.model.SameAccountTransferException;
import com.dawnrock.ddd.domain.model.Transaction;

/**
 * Servicio de dominio de las transferencias entre dos cuentas. Sin estado y sin dependencias de infraestructura: solo
 * coordina las reglas de {@code CheckingAccount}, no añade reglas de saldo propias.
 */
public class MoneyTransferService {

    /**
     * Intenta retirar el importe del origen y, solo si la retirada se aprueba, lo ingresa en el destino.
     *
     * @param source la cuenta de origen, de la que sale el importe
     * @param target la cuenta de destino, en la que se ingresa si la retirada se aprueba
     * @param amount el importe a transferir, en la divisa de la cuenta de destino
     * @return la retirada registrada en el origen; su estado es el resultado de la transferencia
     */
    public Transaction transfer(CheckingAccount source, CheckingAccount target, MonetaryAmount amount) {
        if (source.equals(target)) {
            throw new SameAccountTransferException(source.accountNumber());
        }
        Currency targetCurrency = target.currentBalance().currency();
        if (!amount.currency().equals(targetCurrency)) {
            throw new CurrencyMismatchException(targetCurrency, amount.currency());
        }
        Transaction withdrawal = source.tryWithdrawForTransfer(amount, target.accountNumber());
        if (withdrawal.isApproved()) {
            target.depositFromTransfer(amount, source.accountNumber());
        }
        return withdrawal;
    }
}
