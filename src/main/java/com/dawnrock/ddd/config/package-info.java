/**
 * Configuración del hexágono: el único lugar que conoce a la vez los puertos y sus adaptadores. Construye el núcleo
 * a mano, sin anotaciones de Spring en sus servicios, y le entrega los adaptadores de salida por el tipo de su puerto.
 * Aquí están también la activación de la programación, las propiedades de la política de cotizaciones y la
 * configuración del libro mayor. Nadie depende de este paquete.
 */
package com.dawnrock.ddd.config;
