package com.dawnrock.ddd.domain.model;

/**
 * El plan de cuentas del libro mayor (#259): las cuentas contables en las que se asientan los movimientos. Es un
 * enum, no una tabla: añadir una cuenta es un cambio de código que se revisa como cualquier otro.
 */
public enum LedgerAccount {

    /** Caja y bancos en euros: los euros que entran y salen del banco. */
    CASH(Nature.ASSET),
    /** Posición en divisa: lo que el banco recibe de los clientes en otras divisas, al tipo de mercado. */
    FOREIGN_CURRENCY_POSITION(Nature.ASSET),
    /** Depósitos de clientes: lo que el banco debe a los titulares de las cuentas corrientes. */
    CUSTOMER_DEPOSITS(Nature.LIABILITY),
    /** Ingresos por cambio de divisa: el margen ganado por el banco (R40). */
    FX_INCOME(Nature.INCOME),
    /** Gastos de explotación y ajustes: una diferencia de caja, una comisión; solo la mueven los asientos manuales (#260). */
    OPERATING_EXPENSES(Nature.EXPENSE),
    /** Fondos propios del banco: el capital aportado; solo lo mueven los asientos manuales (#260). */
    BANK_EQUITY(Nature.EQUITY),
    /** Ganancias no realizadas por divisa: lo que gana la posición en divisa al revalorizarla (R45); solo la mueven las revalorizaciones. */
    UNREALIZED_FX_GAINS(Nature.INCOME),
    /** Pérdidas no realizadas por divisa: lo que pierde la posición en divisa al revalorizarla (R45); solo la mueven las revalorizaciones. */
    UNREALIZED_FX_LOSSES(Nature.EXPENSE);

    /** La naturaleza de una cuenta contable: decide en qué lado aumenta su saldo. */
    public enum Nature {
        /** Activo: aumenta con el debe. */
        ASSET,
        /** Pasivo: aumenta con el haber. */
        LIABILITY,
        /** Ingreso: aumenta con el haber. */
        INCOME,
        /** Gasto: aumenta con el debe. */
        EXPENSE,
        /** Patrimonio neto: aumenta con el haber. */
        EQUITY
    }

    private final Nature nature;

    LedgerAccount(Nature nature) {
        this.nature = nature;
    }

    /**
     * Naturaleza de la cuenta: decide en qué lado aumenta su saldo.
     *
     * @return la naturaleza de la cuenta contable
     */
    public Nature nature() {
        return nature;
    }

    /**
     * Si el saldo de la cuenta aumenta con el debe (activo y gasto) y no con el haber (pasivo, ingreso y patrimonio).
     *
     * @return {@code true} si su saldo aumenta con el debe
     */
    public boolean isDebitNormal() {
        return nature == Nature.ASSET || nature == Nature.EXPENSE;
    }
}
