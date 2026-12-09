package com.dawnrock.ddd.domain.model;

import java.util.Objects;

/**
 * Factoría de {@link CheckingAccount}: abrir una cuenta necesita dos colaboradores externos, que son puertos de salida.
 * {@link AccountNumberSequence} da el IBAN nuevo e {@link IncomeVerifier} los ingresos anuales verificados del
 * titular. La factoría valida lo que depende del mundo exterior (R20); el resto de invariantes los protege el
 * agregado.
 *
 * <p>R20: el titular se registra como {@link CustomerSegment#HIGH_NET_WORTH} solo si sus ingresos verificados superan
 * {@code 100.000,00 €}; con ingresos menores, iguales al umbral o sin verificar, es {@link CustomerSegment#RETAIL}.
 */
public final class CheckingAccountFactory {

    private final AccountNumberSequence numbering;
    private final IncomeVerifier incomeVerifier;

    /**
     * Crea la factoría con la numeración de cuentas y el verificador de ingresos que usa para abrir cuentas.
     *
     * @param numbering      numeración que da el número de cada cuenta nueva
     * @param incomeVerifier verificador que da los ingresos anuales verificados del titular
     */
    public CheckingAccountFactory(AccountNumberSequence numbering, IncomeVerifier incomeVerifier) {
        this.numbering = Objects.requireNonNull(numbering, "La numeración de cuentas es obligatoria");
        this.incomeVerifier = Objects.requireNonNull(incomeVerifier, "El verificador de ingresos es obligatorio");
    }

    /**
     * Abre una cuenta para un titular con ese nombre y ese NIF. Pide un número de cuenta nuevo y decide el segmento del
     * titular según sus ingresos verificados.
     *
     * @param holderName     nombre completo del titular
     * @param taxId          NIF del titular
     * @param initialDeposit depósito inicial con el que se abre la cuenta
     * @return la cuenta abierta
     */
    public CheckingAccount open(String holderName, TaxId taxId, MonetaryAmount initialDeposit) {
        Objects.requireNonNull(taxId, "El NIF del titular es obligatorio");
        AccountHolder holder = AccountHolder.register(holderName, taxId, segmentFor(taxId));
        return CheckingAccount.open(numbering.next(), holder, initialDeposit);
    }

    /**
     * Abre una cuenta para un cliente registrado: el titular copia su nombre y su documento.
     *
     * @param customer       cliente que abre la cuenta
     * @param initialDeposit depósito inicial con el que se abre la cuenta
     * @return la cuenta abierta
     */
    public CheckingAccount open(Customer customer, MonetaryAmount initialDeposit) {
        Objects.requireNonNull(customer, "El cliente es obligatorio");
        return open(customer.fullName(), customer.taxId(), initialDeposit);
    }

    /**
     * Un número de cuenta nuevo de monA Bank, para sustituir el de una cuenta existente (R32).
     *
     * @return el número de cuenta nuevo
     */
    public AccountNumber nextAccountNumber() {
        return numbering.next();
    }

    private CustomerSegment segmentFor(TaxId taxId) {
        return HighNetWorthIncome.isMetBy(incomeVerifier.verifiedAnnualIncome(taxId))
                ? CustomerSegment.HIGH_NET_WORTH
                : CustomerSegment.RETAIL;
    }
}
