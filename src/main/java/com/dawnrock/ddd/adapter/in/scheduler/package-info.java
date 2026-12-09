/**
 * Adaptador de entrada programado: las tareas que llaman al hexágono por el reloj, en lugar de por una petición.
 * {@code SegmentReviewScheduler} pide cada día la revisión de segmentos de las cuentas, y
 * {@code GeneralLedgerRevaluationScheduler} revalora cada día la posición en divisa. Solo usan los puertos de entrada
 * {@code SegmentReviewCommands} y {@code RevaluationCommands}; la activación de la programación está en {@code config}.
 */
package com.dawnrock.ddd.adapter.in.scheduler;
