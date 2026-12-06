package com.dawnrock.ddd.adapter.out.persistence;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

/** Acceso de Spring Data a las filas de las cotizaciones de cambio (#257). Solo lo usa {@link JpaCurrencyQuoteRepository}. */
interface CurrencyQuoteJpaRepository extends JpaRepository<CurrencyQuoteEntity, UUID> {
}
