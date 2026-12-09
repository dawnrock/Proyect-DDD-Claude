/**
 * Adaptadores de salida de persistencia: implementan los puertos de salida del dominio y de {@code application}
 * con JPA sobre PostgreSQL (en local y en los tests, H2 en modo PostgreSQL), con el esquema versionado por Flyway.
 * Las entidades JPA no son los agregados: los mappers los reconstruyen con {@code reconstitute}, y solo este
 * paquete lo puede llamar. Depende de Spring Data y JPA, y solo conoce el dominio y los puertos de {@code application}.
 */
package com.dawnrock.ddd.adapter.out.persistence;
