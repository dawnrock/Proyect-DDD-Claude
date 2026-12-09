/**
 * Adaptador de salida de eventos de dominio: implementa el puerto {@code DomainEventPublisher} con un outbox en
 * base de datos. {@code OutboxDomainEventPublisher} guarda cada evento en la misma transacción que su agregado, y
 * {@code OutboxRelay} los entrega después, en orden y al menos una vez, a los consumidores de
 * {@code application.listener}. {@code DomainEventTypes} registra el nombre lógico y el JSON de cada tipo de evento.
 */
package com.dawnrock.ddd.adapter.out.event;
