/**
 * Adaptador de salida simulado de la agencia tributaria: implementa el puerto {@code IncomeVerifier} del dominio
 * con una tabla fija de ingresos verificados para los titulares de demostración, sin consultar ningún servicio real.
 * Un NIF que no está en la tabla no se puede verificar.
 */
package com.dawnrock.ddd.adapter.out.taxagency;
