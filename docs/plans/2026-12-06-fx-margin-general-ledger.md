# Plan: Book the currency-exchange margin in a double-entry general ledger

- **Issue:** [#259](https://github.com/dawnrock/Proyect-DDD-Claude/issues/259)
- **Type:** feature
- **Phase:** 2 · Hexagonal architecture
- **Base branch:** `Hexagonal`
- **Date:** 2026-12-06
- **Status:** done (approved by the user on 2026-12-06 with every movement booked, REST and web, and the V5 backfill)
- **Total estimate:** ~175 min (19 tasks: T0 + 12 back + 3 web + 3 both)

## Goal

Since #257 a customer can pay pounds, dollars or Swiss francs into their euro account at a quoted rate (market rate × (1 − margin)), but what monA Bank earns with that margin is recorded nowhere: it can only be deduced from `currency_quote`. We keep a **double-entry general ledger** whose debits and credits always balance, and we book in it **every movement of money** from now on and from the start (the user's decision, 2026-12-06): deposits, withdrawals, transfers and **currency exchanges**, so the balance of *Customer deposits* always equals the sum of the accounts' balances. A currency exchange debits the bank's foreign-currency position at market value and credits **FX income** with the **margin earned**. The **administrator is the manager of the general ledger and of the bank's ledger accounts**: only they see it, on the web and through the REST API, as one table with the **totals per currency** and the **total of the ledger**. The movements and exchanges made before this issue are rebuilt in the V5 migration from `account_transaction` and the redeemed quotes.

Example (100 GBP into a EUR account, market rate 1.17, margin 0.5 %), two entries from two events:

| Entry (event) | Ledger account | Debit | Credit |
| ------------- | -------------- | ----- | ------ |
| Exchange (`CurrencyExchanged`) | Foreign-currency position (100 GBP at the market rate) | 117.00 € | |
| | Cash (EUR) — the euros the bank gives for the pounds | | 116.42 € |
| | FX income (margin earned) | | 0.58 € |
| Deposit (`MoneyDeposited`) | Cash (EUR) | 116.42 € | |
| | Customer deposits | | 116.42 € |
| **Total** | | **233.42 €** | **233.42 €** |

Cash nets to zero (no euros entered the bank), customer deposits grow by 116.42 € and the bank earns 0.58 €. A deposit in euros is only the second entry; a withdrawal is its reverse; a transfer is a withdrawal on one account and a deposit on the other, so cash nets to zero again.

### Out of scope

- Manual journal entries, closing periods and revaluing the foreign-currency position at today's rate: separate follow-up issues (see *Risks and open questions*). Here the administrator only consults.
- Selling the foreign-currency position and fees on other operations.
- A rejected withdrawal (`WithdrawalRejected`) moves no money and books nothing.
- A detail screen per journal entry or per day: the table only shows totals per currency and the ledger total (the user's decision).
- Changing `Monolithic` (frozen).

## Context

| Layer / package | File | Change |
| --------------- | ---- | ------ |
| `domain.model` | `CurrencyQuote.java` | `marketValue()` and `marginEarned()`; `redeem` records `CurrencyExchanged`; `pullDomainEvents()` |
| `domain.model` | `CurrencyExchanged.java` (new) | Domain event: account, quote, original amount, market rate, applied rate, market value, converted amount, margin earned, instant |
| `domain.model` | `LedgerAccount.java`, `EntrySide.java`, `JournalLine.java`, `JournalEntry.java` (new) | Chart of accounts (enum), debit/credit, a line (VO) and the journal entry (aggregate, R38) with its factories for a deposit, a withdrawal and an exchange (R39, R42) |
| `domain.model` | `GeneralLedgerReport.java` (new) | VO: totals per currency, the balance of each ledger account and the ledger total, folded from the entries |
| `domain.model` | `JournalEntryRepository.java`, `JournalSource.java` (new) | Output port: `save`, `existsFor(JournalSource)`, `findAll`; the source is the event kind and the id of the transaction or quote |
| `application` | `GeneralLedgerQueries.java` (input port), `GeneralLedgerService.java`, `GeneralLedgerSummary`, `CurrencyLedgerTotals`, `LedgerTotals` (new); `AccountChanges`, `ForeignCurrencyDepositService` | Admin-only query; booking deposits, withdrawals and exchanges (idempotent); the quote's events published in the same unit of work |
| `application.listener` | `GeneralLedgerListener.java` (new) | `@EventListener` on `MoneyDeposited`, `MoneyWithdrawn` and `CurrencyExchanged` → books the entry |
| `adapter.out.event` | `DomainEventTypes.java` | Register `CurrencyExchanged` |
| `adapter.out.persistence` | `V5__general_ledger.sql`, `JournalEntryEntity`, `JournalLineEntity`, `JournalEntryJpaRepository`, `JournalEntryMapper`, `JpaJournalEntryRepository` (new) | Tables `journal_entry`/`journal_line`; backfill from the approved transactions and the redeemed quotes |
| `config` | `GeneralLedgerConfiguration.java` (new) | Wiring of the service and the listener |
| `adapter.in.rest` | `GeneralLedgerController.java`, `GeneralLedgerResponse.java` (new), `ApiSecurityConfig` | `GET /api/bank/general-ledger`, `ADMIN` only |
| `adapter.in.web` | `GeneralLedgerWebController.java` (new), `WebSecurityConfig`, `templates/bank/general-ledger.html`, `fragments/layout.html` | `GET /bank/general-ledger`, `ADMIN` only; link in the administrator's header |
| `i18n` | `messages*.properties` (es, en, ca, eu) | Screen texts and ledger account names |
| docs | ADR 0033, `glosario.md`, `threat-model.md`, `fase-2-hexagonal.md`, `openapi.yaml` + `CHANGELOG.md`, contract `docs/contracts/general-ledger.md` | — |

**DDD decisions**

- **Bounded context.** The general ledger is accounting, not checking accounts: it is fed by the `MoneyDeposited`, `MoneyWithdrawn` and `CurrencyExchanged` events through the outbox (ADR 0021), **eventually consistent** with the accounts (a few seconds). The alternative, writing the entry in the deposit's unit of work, couples both models; the outbox already guarantees that the event survives if the deposit is committed. ADR 0033 records it.
- **One entry per event.** Each event is booked on its own against **Cash (EUR)**: a deposit debits cash and credits customer deposits, a withdrawal the reverse, an exchange debits the position and credits cash and FX income. The events do not change shape: `MoneyDeposited` does not need to know whether it came from a transfer or an exchange, because cash nets to zero in both cases. The alternative, adding the origin to the events to book transfers as customer-to-customer, is in ADR 0033.
- **Who records the exchange event.** `CurrencyQuote.redeem` records `CurrencyExchanged`: the quote is the one that knows the market rate, the margin and its own id. `ForeignCurrencyDepositService` publishes it in the same unit of work as `MoneyDeposited` (`AccountChanges` collects the quote's events too).
- **Margin earned (R40)** = `marketRate.convert(original)` (rounded HALF_UP to the account currency's digits, R12) − converted amount. It is never negative (the applied rate is ≤ the market rate and both conversions round the same way) and it makes the exchange entry balance **exactly**: market value = converted + margin.
- **Ledger currency.** The ledger is kept in **EUR**, the currency of every account (accounts in another currency are out of scope since #257). The foreign-currency position line keeps the foreign amount as well (`foreignAmount`), which gives the totals per currency. A journal line in another currency than EUR is rejected.
- **Chart of accounts** as an enum (no table): `CASH` (asset, cash and banks in EUR), `FOREIGN_CURRENCY_POSITION` (asset), `CUSTOMER_DEPOSITS` (liability), `FX_INCOME` (income). Adding one is a code change, reviewed like any other.
- **`JournalEntry`** is an aggregate: id, source (`JournalSource`: kind `DEPOSIT`/`WITHDRAWAL`/`CURRENCY_EXCHANGE` + id of the transaction or quote, **unique**), the customer account it concerns, booked at, lines. Invariants (R38): at least two lines, positive amounts in EUR, debits = credits. A zero margin books only two lines.
- **Idempotency.** The outbox delivers at least once: the service checks `existsFor(source)` and the table has a unique index on `(source_kind, source_id)`, so a second delivery books nothing.
- **Reconciliation (R42).** The balance of *Customer deposits* equals the sum of the balances of all checking accounts; an integration test checks it after deposits, withdrawals, transfers and exchanges, and the report shows both figures so the administrator sees they match. A pending deposit in the outbox makes them differ for a few seconds.
- **Report.** `GeneralLedgerReport.of(entries)` folds the entries in the domain (the totals stay testable without a database). Loading every entry is fine for a practice project; a SQL aggregate is noted as pending.
- **Access.** `GeneralLedgerService.summary(Caller)` rejects a non-administrator with `ForbiddenOperationException` (defence in depth), and both security configurations restrict the paths to `ADMIN` (`/api/bank/**`, `/bank/**`).
- **Backfill (V5).**
  - For each **approved** row of `account_transaction` (deposits, withdrawals, the initial deposits of the openings and both sides of the transfers), a deposit or withdrawal entry with `id = source_id = transaction id` and `booked_at = occurred_on`. Rejected withdrawals are skipped.
  - For each redeemed `currency_quote`, an exchange entry with `id = source_id = quote id` and `booked_at = quoted_at` (the quote is redeemed within its 30 s validity; the redemption instant was not stored). The margin is `round(original_amount × market_rate, 2) − converted_amount`, which assumes EUR accounts (true today). The income line is only inserted when the margin is positive.
  - Events of these movements still pending in the outbox when V5 runs find their entry already booked and are skipped (idempotency).
  - Same SQL for PostgreSQL and H2 in PostgreSQL mode, with no UUID function.

**New business rules (glossary)**

| Rule | Text |
| ---- | ---- |
| R38 | A journal entry has at least two lines, each with a positive amount in the ledger currency (EUR), and its debits equal its credits |
| R39 | Every currency exchange is booked once in the general ledger: debit the foreign-currency position at market value, credit cash with the converted amount and FX income with the margin earned |
| R40 | The margin earned is the original amount at the market rate (rounded to the account currency's digits) minus the converted amount; it is never negative |
| R41 | Only the administrator, the manager of the general ledger, sees the ledger and its accounts |
| R42 | Every approved deposit and withdrawal is booked once against cash, so the balance of customer deposits equals the sum of the checking accounts' balances |

New terms: *general ledger*, *journal entry*, *journal line*, *ledger account* (chart of accounts), *debit/credit*, *cash*, *customer deposits*, *foreign-currency position*, *FX income*, *margin earned*, *market value*, *reconciliation*.

## Tasks

### [x] T0 — Contract (~10 min)

- **Side:** both
- **Layer:** application · docs
- **Files:** `docs/contracts/general-ledger.md`, `GeneralLedgerQueries`, `GeneralLedgerSummary`, `CurrencyLedgerTotals`, `LedgerTotals` (records without logic), fragment of `docs/api/openapi.yaml`
- **Depends on:** —
- **What to do:**
  1. Write the contract from `implement-plan-team/assets/contract-template.md`:
     - `GeneralLedgerSummary summary(Caller caller)`.
     - `GeneralLedgerSummary(List<CurrencyLedgerTotals> currencies, LedgerTotals total, String ledgerCurrency)`.
     - `CurrencyLedgerTotals(String currency, BigDecimal amountIn, BigDecimal amountOut, BigDecimal valueInLedgerCurrency, BigDecimal marginEarned, long operations)`: one row for EUR (deposits in, withdrawals out) and one per foreign currency received (exchanges), EUR first and then by currency code.
     - `LedgerTotals(BigDecimal debits, BigDecimal credits, BigDecimal cash, BigDecimal foreignCurrencyPosition, BigDecimal customerDeposits, BigDecimal accountBalances, BigDecimal fxIncome, long entries)`: `accountBalances` is the sum of the checking accounts' balances, for the reconciliation (R42).
  2. Errors:

     | Error | Web | REST |
     | ----- | --- | ---- |
     | not an administrator | 403 page | 403 |
     | not signed in | login | 401 |

  3. REST: `GET /api/bank/general-ledger` → 200 + `GeneralLedgerResponse` (same fields). Screen: `GET /bank/general-ledger`, one table (one row per currency, a total row with debits = credits, FX income and customer deposits next to the accounts' balances), an empty state, link in the administrator's header.
  4. backend-dev and web-dev review and agree on it.
- **Acceptance criteria:**
  - [x] Contract agreed and frozen in a commit; `./mvnw verify` compiles against the new types.

### [x] T1 — Market value and margin earned of a quote (~5 min)

- **Side:** back
- **Layer:** domain
- **Files:** `CurrencyQuote.java`, `CurrencyQuoteTests.java`
- **Depends on:** T0
- **What to do:**
  1. `marketValue()` = `marketRate.convert(originalAmount)`; `marginEarned()` = market value − converted amount (R40).
- **Acceptance criteria:**
  - [x] Tests: 100 GBP at 1.17 with 0.5 % → 117.00 €, 116.42 €, 0.58 €; a zero margin gives 0.00 €; market value = converted + margin for several amounts (never negative).

### [x] T2 — `CurrencyExchanged` event (~10 min)

- **Side:** back
- **Layer:** domain (+ registration in `adapter.out.event`)
- **Files:** `CurrencyExchanged.java`, `CurrencyQuote.java`, `CurrencyQuoteTests.java`, `DomainEventTypes.java`
- **Depends on:** T1
- **What to do:**
  1. `record CurrencyExchanged(UUID accountId, UUID quoteId, MonetaryAmount original, BigDecimal marketRate, BigDecimal appliedRate, MonetaryAmount marketValue, MonetaryAmount converted, MonetaryAmount marginEarned, Instant occurredOn) implements DomainEvent`, with the compact constructor checking market value = converted + margin.
  2. `CurrencyQuote.redeem` records it at `now`; `pullDomainEvents()` like `CheckingAccount`. A failed redemption records nothing; `reconstitute` starts with no events.
  3. Register it in `DomainEventTypes` (the existing test fails otherwise).
- **Acceptance criteria:**
  - [x] Tests: a redemption records one event with the right figures; a rejected one (expired, redeemed, another account) records none.
  - [x] The outbox JSON round trip of the event passes.

### [x] T3 — Publish the quote's event with the deposit (~10 min)

- **Side:** back
- **Layer:** application
- **Files:** `AccountChanges.java`, `ForeignCurrencyDepositService.java`, `ForeignCurrencyDepositServiceTests.java`
- **Depends on:** T2
- **What to do:**
  1. `AccountChanges.collect(List<DomainEvent>)` adds a batch to publish at the end of the unit, in order.
  2. `deposit` collects `quote.pullDomainEvents()` after saving the quote: `CurrencyExchanged` then `MoneyDeposited`.
- **Acceptance criteria:**
  - [x] Test: a converted deposit publishes `CurrencyExchanged` and `MoneyDeposited`; a failed one publishes nothing.

### [x] T4 — Chart of accounts, journal line and journal entry (~10 min)

- **Side:** back
- **Layer:** domain
- **Files:** `LedgerAccount.java`, `EntrySide.java`, `JournalLine.java`, `JournalSource.java`, `JournalEntry.java`, `JournalEntryTests.java`
- **Depends on:** T0
- **What to do:**
  1. `enum LedgerAccount { CASH(ASSET), FOREIGN_CURRENCY_POSITION(ASSET), CUSTOMER_DEPOSITS(LIABILITY), FX_INCOME(INCOME) }`; `enum EntrySide { DEBIT, CREDIT }`.
  2. `record JournalLine(LedgerAccount account, EntrySide side, MonetaryAmount amount, Optional<MonetaryAmount> foreignAmount)`: positive amount in EUR.
  3. `record JournalSource(SourceKind kind, UUID id)` with `SourceKind { DEPOSIT, WITHDRAWAL, CURRENCY_EXCHANGE }`.
  4. `JournalEntry`: private constructor, `reconstitute(...)`, accessors in record style, equality by id; R38 checked on creation and on reconstitution.
- **Acceptance criteria:**
  - [x] Tests: an unbalanced entry, a single line, a non-positive amount and a line in another currency are rejected; a balanced one is accepted.

### [x] T5 — Entries for a deposit, a withdrawal and an exchange (~10 min)

- **Side:** back
- **Layer:** domain
- **Files:** `JournalEntry.java`, `JournalEntryTests.java`
- **Depends on:** T2, T4
- **What to do:**
  1. `JournalEntry.forDeposit(MoneyDeposited)` and `forWithdrawal(MoneyWithdrawn)` (R42): source = transaction id, cash against customer deposits.
  2. `JournalEntry.forCurrencyExchange(CurrencyExchanged)` (R39): source = quote id, three lines (two if the margin is zero).
- **Acceptance criteria:**
  - [x] Tests: a 50 € deposit debits cash and credits customer deposits; a withdrawal the reverse; the exchange of the goal gives 117.00 debit / 116.42 + 0.58 credit and keeps 100 GBP on the position line; a zero margin gives two lines.

### [x] T6 — General ledger report (~10 min)

- **Side:** back
- **Layer:** domain
- **Files:** `GeneralLedgerReport.java`, `GeneralLedgerReportTests.java`
- **Depends on:** T5
- **What to do:**
  1. `GeneralLedgerReport.of(Collection<JournalEntry>)`: the balance of each ledger account (debit-normal for assets, credit-normal for liabilities and income), per currency (EUR: in and out; foreign: received, market value, margin, number of exchanges) and the ledger total (debits, credits, entries).
- **Acceptance criteria:**
  - [x] Tests: deposits, a withdrawal, two GBP and one USD exchange give three rows, debits = credits, cash and customer deposits with the right balances; no entries give an empty report with zero totals.

### [x] T7 — Persistence of journal entries (~10 min)

- **Side:** back
- **Layer:** adapter.out (persistence)
- **Files:** `JournalEntryRepository.java` (port), `V5__general_ledger.sql` (tables only), `JournalEntryEntity`, `JournalLineEntity`, `JournalEntryJpaRepository`, `JournalEntryMapper`, `JpaJournalEntryRepository`, `JpaJournalEntryRepositoryTests.java`
- **Depends on:** T4
- **What to do:**
  1. Port: `save`, `existsFor(JournalSource)`, `findAll()`.
  2. `journal_entry(id uuid pk, source_kind varchar, source_id uuid, account_id uuid, booked_at timestamptz, unique (source_kind, source_id))`; `journal_line(entry_id fk, line_no, ledger_account, side, amount numeric(19,2), currency, foreign_amount numeric(19,4) null, foreign_currency null)`, the foreign pair both or neither (check).
- **Acceptance criteria:**
  - [x] Tests: save and reload an entry with its lines; `existsFor`; a second entry with the same source is rejected by the unique index.

### [x] T8 — Backfill of earlier movements and exchanges in V5 (~10 min)

- **Side:** back
- **Layer:** adapter.out (persistence)
- **Files:** `V5__general_ledger.sql`, `GeneralLedgerBackfillMigrationTests.java`
- **Depends on:** T7
- **What to do:**
  1. `insert … select` from the approved rows of `account_transaction` and from `currency_quote where redeemed`: each entry and its lines, as described in *Context*.
  2. The test migrates to V4 with Flyway's `target`, inserts accounts, approved and rejected transactions and redeemed and unredeemed quotes, migrates to V5 and reloads the entries through the repository (so R38 is checked on reconstitution).
- **Acceptance criteria:**
  - [x] Test: one entry per approved transaction and per redeemed quote, none for rejected withdrawals or unredeemed quotes, all balanced, with the margin of the example.
  - [x] Test: after V5, customer deposits equal the sum of the accounts' balances (R42).
  - [x] Runs on H2 (PostgreSQL mode); the SQL uses no database-specific function.

### [x] T9 — Booking service, query and listener (~10 min)

- **Side:** back
- **Layer:** application · config
- **Files:** `GeneralLedgerService.java`, `GeneralLedgerListener.java`, `GeneralLedgerConfiguration.java`, `GeneralLedgerServiceTests.java`
- **Depends on:** T3, T6, T7
- **What to do:**
  1. `book(MoneyDeposited)`, `book(MoneyWithdrawn)`, `book(CurrencyExchanged)`: skip if `existsFor(source)`, otherwise save the entry.
  2. `summary(Caller)`: `ForbiddenOperationException` for a non-administrator; maps `GeneralLedgerReport` to the contract's views, with `accountBalances` from `CheckingAccountRepository`.
  3. Listener `@EventListener` on the three events (joins the relay's transaction); wiring in `config`.
- **Acceptance criteria:**
  - [x] Tests: booking the same event twice saves one entry; a customer is rejected; the administrator gets the totals.

### [x] T10 — End to end through the outbox (~10 min)

- **Side:** back
- **Layer:** tests (integration)
- **Files:** `GeneralLedgerIntegrationTests.java`
- **Depends on:** T9
- **What to do:**
  1. An opening, a deposit, a withdrawal, a rejected withdrawal, a transfer and a converted deposit, then `OutboxRelay.relayPending()`: one balanced entry per movement, none for the rejected one, and customer deposits = the sum of the balances (R42).
  2. An event delivered again (row marked pending) books nothing more.
- **Acceptance criteria:**
  - [x] Test green with the fake exchange-rate provider; `OutboxDeliveryTests` still green.

### [x] T11 — REST endpoint (~10 min)

- **Side:** back
- **Layer:** adapter.in (rest)
- **Files:** `GeneralLedgerController.java`, `GeneralLedgerResponse.java`, `ApiSecurityConfig.java`, `GeneralLedgerControllerTests.java`
- **Depends on:** T9
- **What to do:**
  1. `GET /api/bank/general-ledger` → 200 + `GeneralLedgerResponse` (schema `GeneralLedger`, with `reconciled` as a component); `/api/bank/**` `hasRole("ADMIN")`; `ApiErrorResponses` maps a forbidden `/api/bank/**` to `viewGeneralLedger()`.
- **Acceptance criteria:**
  - [x] Tests: administrator 200 with the totals; customer 403; no token 401.

### [x] T12 — OpenAPI and changelog (~5 min)

- **Side:** back
- **Layer:** docs
- **Files:** `docs/api/openapi.yaml`, `docs/api/CHANGELOG.md`
- **Depends on:** T11
- **What to do:**
  1. Path and the `GeneralLedger` schemas (already added with T0): review the examples, 401/403; `info.version` 2.6.0 → **2.7.0** (only additions, ADR 0014); changelog entry.
- **Acceptance criteria:**
  - [x] `npx @redocly/cli lint docs/api/openapi.yaml` without errors; `oasdiff breaking` finds nothing; `node scripts/check-contract-version.mjs` passes.

### [x] T13 — Web controller (~10 min)

- **Side:** web
- **Layer:** adapter.in (web)
- **Files:** `GeneralLedgerWebController.java`, `WebSecurityConfig.java`, `GeneralLedgerWebControllerTests.java`
- **Depends on:** T0
- **What to do:**
  1. `GET /bank/general-ledger` against a stub of `GeneralLedgerQueries`; `/bank/**` `hasRole("ADMIN")`; htmx navigation like the other screens.
- **Acceptance criteria:**
  - [x] Tests: administrator 200 with the model; customer 403 page; anonymous redirected to login.

### [x] T14 — Screen and texts (~10 min)

- **Side:** web
- **Layer:** adapter.in (web)
- **Files:** `templates/bank/general-ledger.html`, `messages*.properties` (es, en, ca, eu)
- **Depends on:** T13
- **What to do:**
  1. One table: currency, in, out, value in EUR, margin earned, operations; a total row (debits, credits, FX income, customer deposits and the accounts' balances, marked when they match); an empty state. Amounts with `WebFormat.money` per language.
  2. Texts first in Spanish, then translated (ADR 0029); `TemplatesTextTests` stays green.
- **Acceptance criteria:**
  - [x] Test: the rendered page shows the GBP row and the totals; with no entries, the empty-state message.

### [x] T15 — Header link for the administrator (~5 min)

- **Side:** web
- **Layer:** adapter.in (web)
- **Files:** `fragments/layout.html`, `messages*.properties`, a web test
- **Depends on:** T14
- **What to do:**
  1. «Libro mayor» in the header only for `ADMIN`.
- **Acceptance criteria:**
  - [x] Test: the administrator sees the link; a customer does not.

### [x] T16 — Integration of both sides (~5 min)

- **Side:** both
- **Layer:** tests
- **Files:** `GeneralLedgerEndToEndTests.java` (`GeneralLedgerIntegrationTests` stays T10's, booking only)
- **Depends on:** T10, T11, T15
- **What to do:**
  1. With the real service: after a deposit, a converted deposit and the relay, `GET /bank/general-ledger` as the administrator shows the EUR row and the GBP row with 0.58 €, and the REST response carries the same figures.
- **Acceptance criteria:**
  - [x] Test green; `./mvnw verify` green.

### [x] T17 — Documentation (~10 min)

- **Side:** both
- **Layer:** docs
- **Files:** `docs/adr/0033-general-ledger.md`, `docs/dominio/glosario.md`, `docs/arquitectura/threat-model.md`, `docs/arquitectura/fase-2-hexagonal.md`, `docs/ia/*`
- **Depends on:** T16
- **What to do:**
  1. ADR 0033: double entry kept in EUR for every movement, fed by the events through the outbox (eventual consistency), one entry per event against cash, idempotency by source, chart of accounts as an enum, backfill in V5; alternatives (an income ledger only, booking in the accounts' unit of work, events carrying their origin, a multi-currency ledger).
  2. Glossary: R38-R42 with their tests and the new terms. Threat model: the new admin-only data (`/api/bank/**`, `/bank/**`). Phase 2 design: the general ledger.
  3. Project status, `decisiones.md`, `pendientes.md` (SQL aggregate, the follow-up issues), `historial.md`.
- **Acceptance criteria:**
  - [x] Every rule in the glossary names a test that exists.

### [x] T18 — Review fixes (~10 min)

- **Side:** both
- **Layer:** domain · application · adapter.out · tests · docs
- **Files:** `JournalEntry.java`, `JournalEntryTests.java`, `JournalEntryMapper.java`, `JpaJournalEntryRepositoryTests.java`, `GeneralLedgerListenerTests.java`, `LedgerTotalsTests.java`, `docs/ia/pendientes.md`
- **Depends on:** T17
- **What to do:**
  1. `JournalEntry` checks that its lines have the shape of its source (deposit, withdrawal, exchange; the foreign amount only on the position line), on creation and on reconstitution, so a malformed stored entry cannot break the report.
  2. The persistence mapper turns an incoherent stored row (unknown kind, account or side, invalid line) into `IllegalStateException`, like `reconstitute`.
  3. Tests of the listener and of `LedgerTotals.reconciled()`; the minor leftovers in `pendientes.md`.
- **Acceptance criteria:**
  - [x] New tests green and red when the shape check or the mapper's wrapping is removed.

## Global acceptance criteria

**Specific:**

- [x] Every approved deposit, withdrawal and currency exchange ends up as exactly one balanced journal entry (debits = credits), also when the outbox delivers the event twice.
- [x] Customer deposits equal the sum of the checking accounts' balances (R42), also right after the V5 migration.
- [x] Only the administrator sees the general ledger: on the web and through `GET /api/bank/general-ledger`, as totals per currency and the ledger total.

**Fixed:**

- [x] All tasks and their criteria are checked.
- [x] `./mvnw verify` ends in `BUILD SUCCESS` (JUnit + ArchUnit).
- [x] `./mvnw spring-boot:run` starts and `GET /actuator/health` returns `{"status":"UP"}`.
- [x] The phase architecture is respected (hexagonal: dependencies point to the hexagon), verified by ArchUnit.
- [x] The domain only depends on the JDK (rule D1, which also rejects Lombok; ADR 0009 and 0026), verified by ArchUnit.
- [x] New tests follow `src/test/CLAUDE.md` (method name in English camelCase + `@DisplayName` in Spanish).
- [x] No dependencies added beyond the planned ones (or justified in an ADR).
- [x] If the API changes: `docs/api/openapi.yaml` reflects it with `info.version` bumped per ADR 0014 and an entry in `docs/api/CHANGELOG.md`, `npx @redocly/cli lint docs/api/openapi.yaml` has no errors and `node scripts/contract-test.mjs` passes.
- [x] Any new business term is in `docs/dominio/glosario.md`.
- [x] Documentation written or changed by this plan is in English.
- [x] Project status updated: issue status and next step in `docs/ia/estado-del-proyecto.md` (kept short), new decisions in `decisiones.md`, pending items in `pendientes.md` and a row in `historial.md`.

## Risks and open questions

- **Eventual consistency.** An entry appears a few seconds after its movement (relay every 2 s), so the reconciliation can differ for that long. A failed delivery after `maxAttempts` leaves a movement without an entry; it stays in the outbox as failed, like any other event, and the reconciliation shows the difference.
- **Transfers through cash.** A transfer is booked as a withdrawal and a deposit, each against cash (nets to zero), not as one customer-to-customer entry; the events keep their shape.
- **Backfill approximations.** An exchange's `booked_at` is the quote instant, not the redemption instant; the margin assumes EUR accounts with two decimals (true today).
- **Follow-up issues (proposed, to create if the user agrees):** manual journal entries by the administrator (adjustments and reversals, balanced, with a reason, audited); revaluation of the foreign-currency position at the day's rate (unrealised FX gain or loss, through the existing `ExchangeRateProvider`); closing periods (monthly close, income to retained earnings, closed periods locked), the least useful for this practice project.
- **Report in memory.** `findAll` + fold in the domain; with many entries it should become a SQL aggregate (noted in `pendientes.md`).
- **Diagram.** If ADR 0033 or the phase 2 design gets a diagram, it is shown to the user before committing it.
