-- Ingreso en otra divisa con cotización (#257). Vale para PostgreSQL (Neon) y para H2 en modo PostgreSQL.

-- Agregado CurrencyQuote: la cotización de un cambio de divisa, de un solo uso (R36). Sin clave foránea a la cuenta, como
-- account_owner: la cuenta se carga antes de cotizar y nunca se borra. La columna version es el bloqueo optimista que
-- decide qué canje gana si dos llegan a la vez (R36).
create table currency_quote (
    id                uuid           not null primary key,
    account_id        uuid           not null,
    original_amount   numeric(19, 4) not null,
    original_currency varchar(3)     not null,
    market_rate       numeric(24, 12) not null,
    rate_date         date           not null,
    margin            numeric(12, 10) not null,
    applied_rate      numeric(19, 8) not null,
    converted_amount  numeric(19, 2) not null,
    converted_currency varchar(3)    not null,
    quoted_at         timestamp(6) with time zone not null,
    expires_at        timestamp(6) with time zone not null,
    redeemed          boolean        not null,
    version           bigint         not null
);

-- El cambio de un ingreso convertido (R37): importe y divisa de origen y tipo aplicado. Los tres a la vez o ninguno; los
-- movimientos anteriores se quedan sin cambio.
alter table account_transaction add column original_amount   numeric(19, 4);
alter table account_transaction add column original_currency varchar(3);
alter table account_transaction add column exchange_rate     numeric(19, 8);
alter table account_transaction add constraint ck_account_transaction_conversion check (
    (original_amount is null and original_currency is null and exchange_rate is null)
    or (original_amount is not null and original_currency is not null and exchange_rate is not null));
