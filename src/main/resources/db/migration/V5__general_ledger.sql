-- Libro mayor de partida doble (#259). Vale para PostgreSQL (Neon) y para H2 en modo PostgreSQL.

-- Agregado JournalEntry: un asiento por suceso (ingreso, retirada o cambio de divisa). La fuente (clase de suceso e id
-- del movimiento o de la cotización) es única: así un evento que el outbox entrega dos veces se asienta una sola. Sin
-- clave foránea a la cuenta, como currency_quote y account_owner.
create table journal_entry (
    id          uuid         not null primary key,
    source_kind varchar(20)  not null,
    source_id   uuid         not null,
    account_id  uuid         not null,
    booked_at   timestamp(6) with time zone not null,
    constraint uk_journal_entry_source unique (source_kind, source_id)
);

-- Las líneas del asiento, en orden (line_no). La posición en divisa guarda además el importe en la divisa extranjera:
-- importe y divisa a la vez o ninguno.
create table journal_line (
    entry_id         uuid           not null,
    line_no          integer        not null,
    ledger_account   varchar(30)    not null,
    side             varchar(6)     not null,
    amount           numeric(19, 2) not null,
    currency         varchar(3)     not null,
    foreign_amount   numeric(19, 4),
    foreign_currency varchar(3),
    constraint pk_journal_line primary key (entry_id, line_no),
    constraint fk_journal_line_entry foreign key (entry_id) references journal_entry (id),
    constraint ck_journal_line_foreign check (
        (foreign_amount is null and foreign_currency is null)
        or (foreign_amount is not null and foreign_currency is not null))
);

-- Reconstrucción de lo anterior al libro mayor: un asiento por cada movimiento aprobado y por cada cotización canjeada.
-- Las retiradas rechazadas no mueven dinero y no se asientan. Todas las cuentas están en euros (#257). Los eventos de
-- estos movimientos que aún esperen en el outbox encontrarán su asiento ya hecho y no lo duplicarán (la fuente es única).

-- Ingresos y retiradas aprobados (también el depósito inicial de las aperturas y los dos lados de las transferencias): el
-- id del asiento y su fuente son el id del movimiento, y se asienta en el instante del movimiento.
insert into journal_entry (id, source_kind, source_id, account_id, booked_at)
select id, type, id, account_id, occurred_on
from account_transaction
where status = 'APPROVED';

-- Ingreso: debe en caja y haber en depósitos de clientes. Retirada: lo inverso.
insert into journal_line (entry_id, line_no, ledger_account, side, amount, currency)
select id, 0, case when type = 'DEPOSIT' then 'CASH' else 'CUSTOMER_DEPOSITS' end, 'DEBIT', amount, currency
from account_transaction
where status = 'APPROVED'
union all
select id, 1, case when type = 'DEPOSIT' then 'CUSTOMER_DEPOSITS' else 'CASH' end, 'CREDIT', amount, currency
from account_transaction
where status = 'APPROVED';

-- Cambios de divisa: una cotización canjeada. El instante de canje no se guardó: se usa el de la cotización (se canjea
-- dentro de su validez, de 30 s).
insert into journal_entry (id, source_kind, source_id, account_id, booked_at)
select id, 'CURRENCY_EXCHANGE', id, account_id, quoted_at
from currency_quote
where redeemed;

-- Debe en la posición en divisa al valor de mercado (con el importe original), haber en caja por lo convertido.
-- El valor de mercado es el original al tipo de mercado, redondeado a los decimales del euro (R40).
insert into journal_line (entry_id, line_no, ledger_account, side, amount, currency, foreign_amount, foreign_currency)
select id, 0, 'FOREIGN_CURRENCY_POSITION', 'DEBIT', round(original_amount * market_rate, 2), converted_currency,
       original_amount, original_currency
from currency_quote
where redeemed
union all
select id, 1, 'CASH', 'CREDIT', converted_amount, converted_currency, null, null
from currency_quote
where redeemed;

-- El margen ganado (haber en ingresos por cambio) solo si es positivo: con margen cero el asiento tiene dos líneas.
insert into journal_line (entry_id, line_no, ledger_account, side, amount, currency)
select id, 2, 'FX_INCOME', 'CREDIT', round(original_amount * market_rate, 2) - converted_amount, converted_currency
from currency_quote
where redeemed
  and round(original_amount * market_rate, 2) - converted_amount > 0;
