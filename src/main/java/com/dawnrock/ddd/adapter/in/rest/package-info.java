/**
 * Adaptador de entrada REST de la API {@code /api}: convierte las peticiones HTTP en commands y consultas de los
 * puertos de entrada, y las respuestas en records JSON. Contiene los controladores de cuentas, transferencias,
 * movimientos manuales y libro mayor, la traducción de errores a {@code ProblemDetail} (RFC 9457) y la seguridad JWT
 * de la API. Depende de Spring Web y de {@code application}, y del dominio solo a través de sus errores.
 */
package com.dawnrock.ddd.adapter.in.rest;
