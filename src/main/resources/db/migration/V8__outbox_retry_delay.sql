-- Espera entre los intentos de entrega de un evento (#298, ADR 0021). Vale para PostgreSQL (Neon) y para H2 en modo
-- PostgreSQL. Vacía: el evento se entrega en la pasada siguiente, o ya no espera a ningún intento.
alter table domain_event_outbox add column next_attempt_at timestamp(6) with time zone;

-- Los que ya habían fallado alguna vez y seguían pendientes: su siguiente intento ya ha vencido.
update domain_event_outbox set next_attempt_at = recorded_at
where attempts > 0 and published_at is null and failed_at is null;
