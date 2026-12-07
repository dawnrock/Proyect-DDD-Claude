-- Asientos manuales del administrador y sus anulaciones (#260). Vale para PostgreSQL (Neon) y para H2 en modo PostgreSQL.

-- Un asiento manual o una anulación no se refiere a la cuenta de ningún cliente: account_id pasa a ser opcional.
alter table journal_entry alter column account_id drop not null;

-- Por qué se asentó y quién (el usuario del administrador). La fuente única (source_kind, source_id) ya impide anular
-- dos veces un asiento: la de una anulación es (REVERSAL, id del asiento anulado).
alter table journal_entry add column reason varchar(500);
alter table journal_entry add column posted_by varchar(100);

-- Motivo y autor existen exactamente en los asientos manuales y las anulaciones, que no llevan cuenta de cliente; los
-- asientos de los sucesos del banco llevan la cuenta y ni motivo ni autor. Los asientos de antes cumplen la segunda rama.
alter table journal_entry add constraint ck_journal_entry_manual check (
    (source_kind in ('MANUAL', 'REVERSAL')
        and account_id is null and reason is not null and posted_by is not null)
    or (source_kind not in ('MANUAL', 'REVERSAL')
        and account_id is not null and reason is null and posted_by is null));
