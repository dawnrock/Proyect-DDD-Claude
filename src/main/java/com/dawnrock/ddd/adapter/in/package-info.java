/**
 * Adaptadores de entrada: el lado izquierdo del hexágono, que traduce cada petición (web, REST, CLI o tarea
 * programada) en una llamada a un puerto de entrada de {@code application}.
 * <p>Su raíz guarda el soporte de seguridad que comparten la API REST y la web: la identidad del usuario, el alta de
 * clientes, los límites de intentos y los eventos de seguridad. Los subpaquetes solo conocen los puertos de entrada y
 * los errores del dominio.
 */
package com.dawnrock.ddd.adapter.in;
