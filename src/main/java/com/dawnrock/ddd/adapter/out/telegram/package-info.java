/**
 * Adaptador de salida de los avisos a una persona: implementa los puertos {@code SecurityAlerts} y
 * {@code DeliveryAlerts} de {@code application} con la Bot API de Telegram, mediante el {@code HttpClient} del JDK. El
 * envío es asíncrono y con tiempo máximo, y un fallo nunca llega al llamador. Sin configurar (como en los tests y en
 * local) no envía nada.
 */
package com.dawnrock.ddd.adapter.out.telegram;
