package com.dawnrock.ddd.domain.model;

/** El lado de una línea de asiento: el debe o el haber. */
public enum EntrySide {
    /** Debe: el lado en el que crecen los activos. */
    DEBIT,
    /** Haber: el lado en el que crecen los pasivos y los ingresos. */
    CREDIT
}
