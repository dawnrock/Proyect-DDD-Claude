/**
 * Adaptadores de salida del tipo de cambio de mercado: implementan el puerto {@code ExchangeRateProvider} del
 * dominio. {@code FakeExchangeRateProvider} es el proveedor por defecto, con una tabla fija y sin red;
 * {@code FrankfurterExchangeRateProvider} lee los tipos diarios del BCE con el {@code HttpClient} del JDK, con un
 * tiempo máximo de 5 segundos y sin clave. La propiedad {@code app.exchange-rates.provider} elige entre ambos.
 */
package com.dawnrock.ddd.adapter.out.exchangerate;
