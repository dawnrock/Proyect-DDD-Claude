-- Revalorización de la posición en divisa al tipo del día (#261). Vale para PostgreSQL (Neon) y para H2 en modo PostgreSQL.

-- La revalorización que asienta un asiento de clase REVALUATION: la divisa, el tipo (euros por unidad, con los mismos 12
-- decimales que una cotización) y el día al que corresponde. Se guarda con el asiento para que el libro enseñe el último
-- tipo sin preguntar al proveedor. La fuente única (source_kind, source_id) ya impide revalorizar dos veces una divisa con
-- el tipo de un mismo día: la de una revalorización es (REVALUATION, id derivado de la divisa y de la fecha del tipo).
alter table journal_entry add column revalued_currency varchar(3);
alter table journal_entry add column revaluation_rate numeric(24, 12);
alter table journal_entry add column rate_date date;

-- Las tres columnas existen exactamente en las revalorizaciones, que no llevan cuenta de cliente ni motivo ni autor (son
-- del banco, no de un cliente ni de un administrador). Se rehace la restricción de V6, que daba por hecho que todo asiento
-- sin cuenta de cliente era manual o una anulación.
alter table journal_entry drop constraint ck_journal_entry_manual;
alter table journal_entry add constraint ck_journal_entry_shape check (
    (source_kind in ('MANUAL', 'REVERSAL')
        and account_id is null and reason is not null and posted_by is not null
        and revalued_currency is null and revaluation_rate is null and rate_date is null)
    or (source_kind = 'REVALUATION'
        and account_id is null and reason is null and posted_by is null
        and revalued_currency is not null and revaluation_rate is not null and rate_date is not null)
    or (source_kind not in ('MANUAL', 'REVERSAL', 'REVALUATION')
        and account_id is not null and reason is null and posted_by is null
        and revalued_currency is null and revaluation_rate is null and rate_date is null));
