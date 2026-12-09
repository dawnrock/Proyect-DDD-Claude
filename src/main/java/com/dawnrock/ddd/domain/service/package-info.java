/**
 * Servicios de dominio: reglas que involucran a más de un agregado o a un puerto de salida y no caben en una sola
 * entidad. {@code MoneyTransferService} coordina las transferencias entre dos cuentas, y {@code SegmentReviewService}
 * vuelve a verificar los ingresos del titular cuando le toca revisión de segmento. Solo depende del modelo y del JDK.
 */
package com.dawnrock.ddd.domain.service;
