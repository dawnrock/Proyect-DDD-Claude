/**
 * Capa de aplicación del hexágono: casos de uso y puertos de entrada. Los servicios ({@code AccountOpeningService},
 * {@code MoneyMovementService}, {@code CheckingAccountQueryService}, {@code GeneralLedgerService}…) implementan los
 * puertos de entrada {@code *Commands} y {@code *Queries}, y usan solo puertos de salida. Aquí también están los
 * puertos de propiedad ({@link AccountOwnershipRepository}, {@link CustomerOwnershipRepository}), la
 * {@link UnitOfWork} y los commands, vistas y {@link Caller} que llevan los datos. Sin Spring, salvo
 * {@code @EventListener} en {@code listener}.
 */
package com.dawnrock.ddd.application;
