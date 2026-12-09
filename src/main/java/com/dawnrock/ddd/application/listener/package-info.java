/**
 * Consumidores de eventos de dominio: reaccionan a los eventos que entrega el relé del outbox. {@code AuditLogListener}
 * anota todos los eventos en el log de auditoría, {@code CustomerNotificationListener} simula el aviso al cliente y
 * {@code GeneralLedgerListener} asienta en el libro mayor los ingresos, las retiradas y los cambios de divisa.
 * Los declara {@code config} y usan {@code @EventListener}, la única dependencia de Spring permitida en el núcleo.
 */
package com.dawnrock.ddd.application.listener;
