package com.dawnrock.ddd.domain.model;

/**
 * Segmento de cliente: clasificación comercial del titular. Decide si la cuenta puede quedar en descubierto. Nadie lo
 * elige: lo deciden el ingreso verificado al abrir la cuenta y, después, el saldo.
 */
public enum CustomerSegment {
    /** Minorista: no puede dejar la cuenta en descubierto (R6). */
    RETAIL,
    /** Alto patrimonio: puede dejar la cuenta en descubierto, hasta el límite (R7, R8). */
    HIGH_NET_WORTH
}
