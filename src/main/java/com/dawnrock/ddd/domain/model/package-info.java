/**
 * Modelo del dominio: agregados, entidades, objetos de valor, eventos, excepciones de negocio y puertos de salida.
 * Es el centro del hexágono: {@code CheckingAccount} es la raíz de la cuenta corriente, {@code JournalEntry} el
 * asiento del libro mayor y {@code CurrencyQuote} la cotización de un cambio de divisa. Solo depende del JDK, con
 * estado privado y sin Lombok. Los puertos de salida, como {@code CheckingAccountRepository} o {@code IncomeVerifier},
 * los implementan los adaptadores de salida.
 */
package com.dawnrock.ddd.domain.model;
