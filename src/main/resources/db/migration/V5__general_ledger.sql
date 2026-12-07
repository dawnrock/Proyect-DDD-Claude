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
