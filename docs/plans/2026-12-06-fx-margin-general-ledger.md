# Plan: Book the currency-exchange margin in a double-entry general ledger

- **Issue:** [#259](https://github.com/dawnrock/Proyect-DDD-Claude/issues/259)
- **Type:** feature
- **Phase:** 2 · Hexagonal architecture
- **Base branch:** `Hexagonal`
- **Date:** 2026-12-06
- **Status:** draft
- **Total estimate:** ~155 min (18 tasks: T0 + 12 back + 3 web + 2 both)

## Goal

Since #257 a customer can pay pounds, dollars or Swiss francs into their euro account at a quoted rate (market rate × (1 − margin)), but what monA Bank earns with that margin is recorded nowhere: it can only be deduced from `currency_quote`. We book **every currency exchange in a double-entry general ledger** whose debits and credits always balance: the bank's foreign-currency position is debited at market value, customer deposits are credited with what the customer receives, and **FX income** is credited with the **margin earned**. The **administrator is the manager of the general ledger and of the bank's ledger accounts**: only they see it, on the web and through the REST API, as one table with the **totals per currency** and the **total of the ledger**. The exchanges made before this issue are rebuilt in the V5 migration from the redeemed quotes.

Example (100 GBP into a EUR account, market rate 1.17, margin 0.5 %):

| Ledger account | Debit | Credit |
| -------------- | ----- | ------ |
| Foreign-currency position (100 GBP at the market rate) | 117.00 € | |
| Customer deposits | | 116.42 € |
| FX income (margin earned) | | 0.58 € |
| **Total** | **117.00 €** | **117.00 €** |

### Out of scope

- Booking the other movements (deposits and withdrawals in EUR, transfers, account openings): the ledger only receives currency exchanges for now, so the *Customer deposits* balance is **not** the sum of the customers' balances. A later issue can book every movement.
- Manual journal entries, opening/closing periods, reversals and selling the foreign-currency position: the administrator only consults.
- Revaluing the foreign-currency position at today's rate (unrealised gains or losses).
- A detail screen per journal entry or per day: the table only shows totals per currency and the ledger total (the user's decision).
- Changing `Monolithic` (frozen).

## Context

| Layer / package | File | Change |
| --------------- | ---- | ------ |
| `domain.model` | `CurrencyQuote.java` | `marketValue()` and `marginEarned()`; `redeem` records `CurrencyExchanged`; `pullDomainEvents()` |
| `domain.model` | `CurrencyExchanged.java` (new) | Domain event: account, quote, original amount, market rate, applied rate, market value, converted amount, margin earned, instant |
| `domain.model` | `LedgerAccount.java`, `EntrySide.java`, `JournalLine.java`, `JournalEntry.java` (new) | Chart of accounts (enum), debit/credit, a line (VO) and the journal entry (aggregate, R38) with its factory for an exchange (R39) |
| `domain.model` | `GeneralLedgerReport.java` (new) | VO: totals per foreign currency and the ledger total, folded from the entries |
| `domain.model` | `JournalEntryRepository.java` (new) | Output port: `save`, `existsForSource`, `findAll` |
| `application` | `GeneralLedgerQueries.java` (input port), `GeneralLedgerService.java`, `GeneralLedgerSummary`, `CurrencyLedgerTotals`, `LedgerTotals` (new); `AccountChanges`, `ForeignCurrencyDepositService` | Admin-only query; booking an exchange (idempotent); the quote's events published in the same unit of work |
| `application.listener` | `GeneralLedgerListener.java` (new) | `@EventListener(CurrencyExchanged)` → books the entry |
| `adapter.out.event` | `DomainEventTypes.java` | Register `CurrencyExchanged` |
| `adapter.out.persistence` | `V5__general_ledger.sql`, `JournalEntryEntity`, `JournalLineEntity`, `JournalEntryJpaRepository`, `JournalEntryMapper`, `JpaJournalEntryRepository` (new) | Tables `journal_entry`/`journal_line`; backfill from the redeemed quotes |
| `config` | `GeneralLedgerConfiguration.java` (new) | Wiring of the service and the listener |
| `adapter.in.rest` | `GeneralLedgerController.java`, `GeneralLedgerResponse.java` (new), `ApiSecurityConfig` | `GET /api/bank/general-ledger`, `ADMIN` only |
| `adapter.in.web` | `GeneralLedgerWebController.java` (new), `WebSecurityConfig`, `templates/bank/general-ledger.html`, `fragments/layout.html` | `GET /bank/general-ledger`, `ADMIN` only; link in the administrator's header |
| `i18n` | `messages*.properties` (es, en, ca, eu) | Screen texts and ledger account names |
| docs | ADR 0033, `glosario.md`, `threat-model.md`, `fase-2-hexagonal.md`, `openapi.yaml` + `CHANGELOG.md`, contract `docs/contracts/general-ledger.md` | — |

**DDD decisions**

- **Bounded context.** The general ledger is accounting, not checking accounts: it is fed by the `CurrencyExchanged` event through the outbox (ADR 0021), **eventually consistent** with the deposit. The alternative, writing the entry in the deposit's unit of work, couples both models; the outbox already guarantees that the event survives if the deposit is committed. ADR 0033 records it.
- **Who records the event.** `CurrencyQuote.redeem` records `CurrencyExchanged`: the quote is the one that knows the market rate, the margin and its own id. `ForeignCurrencyDepositService` publishes it in the same unit of work as `MoneyDeposited` (`AccountChanges` collects the quote's events too).
- **Margin earned (R40)** = `marketRate.convert(original)` (rounded HALF_UP to the account currency's digits, R12) − converted amount. It is never negative (the applied rate is ≤ the market rate and both conversions round the same way) and it makes the entry balance **exactly**: market value = converted + margin.
- **Ledger currency.** The ledger is kept in **EUR**, the currency of every account (accounts in another currency are out of scope since #257). The foreign-currency position line keeps the foreign amount as well (`foreignAmount`), which gives the totals per currency. A journal line in another currency than EUR is rejected.
- **Chart of accounts** as an enum (no table): `FOREIGN_CURRENCY_POSITION` (asset), `CUSTOMER_DEPOSITS` (liability), `FX_INCOME` (income). Adding one is a code change, reviewed like any other.
- **`JournalEntry`** is an aggregate: id, source (the quote id, **unique**), the customer account it concerns, booked at, lines. Invariants (R38): at least two lines, positive amounts in EUR, debits = credits. A zero margin books only two lines.
- **Idempotency.** The outbox delivers at least once: the service checks `existsForSource(quoteId)` and the table has a unique index on `source_id`, so a second delivery books nothing.
- **Report.** `GeneralLedgerReport.of(entries)` folds the entries in the domain (the totals stay testable without a database). Loading every entry is fine for a practice project; a SQL aggregate is noted as pending.
- **Access.** `GeneralLedgerService.summary(Caller)` rejects a non-administrator with `ForbiddenOperationException` (defence in depth), and both security configurations restrict the paths to `ADMIN` (`/api/bank/**`, `/bank/**`).
- **Backfill (V5).** For each redeemed `currency_quote`, an entry with `id = source_id = quote id` and `booked_at = quoted_at` (the quote is redeemed within its 30 s validity; the redemption instant was not stored). The margin is `round(original_amount × market_rate, 2) − converted_amount`, which assumes EUR accounts (true today). The income line is only inserted when the margin is positive. Same SQL for PostgreSQL and H2 in PostgreSQL mode, with no UUID function.

**New business rules (glossary)**

| Rule | Text |
| ---- | ---- |
| R38 | A journal entry has at least two lines, each with a positive amount in the ledger currency (EUR), and its debits equal its credits |
| R39 | Every currency exchange is booked once in the general ledger: debit the foreign-currency position at market value, credit customer deposits with the converted amount and FX income with the margin earned |
| R40 | The margin earned is the original amount at the market rate (rounded to the account currency's digits) minus the converted amount; it is never negative |
| R41 | Only the administrator, the manager of the general ledger, sees the ledger and its accounts |

New terms: *general ledger*, *journal entry*, *journal line*, *ledger account* (chart of accounts), *debit/credit*, *foreign-currency position*, *FX income*, *margin earned*, *market value*.

## Tasks

### [ ] T0 — Contract (~10 min)

- **Side:** both
- **Layer:** application · docs
- **Files:** `docs/contracts/general-ledger.md`, `GeneralLedgerQueries`, `GeneralLedgerSummary`, `CurrencyLedgerTotals`, `LedgerTotals` (records without logic), fragment of `docs/api/openapi.yaml`
- **Depends on:** —
- **What to do:**
  1. Write the contract from `implement-plan-team/assets/contract-template.md`:
     - `GeneralLedgerSummary summary(Caller caller)`.
     - `GeneralLedgerSummary(List<CurrencyLedgerTotals> currencies, LedgerTotals total, String ledgerCurrency)`.
     - `CurrencyLedgerTotals(String currency, BigDecimal foreignAmount, BigDecimal marketValue, BigDecimal customerDeposits, BigDecimal marginEarned, long exchanges)`, sorted by currency code.
     - `LedgerTotals(BigDecimal debits, BigDecimal credits, BigDecimal fxIncome, long entries)`.
  2. Errors:

     | Error | Web | REST |
     | ----- | --- | ---- |
     | not an administrator | 403 page | 403 |
     | not signed in | login | 401 |

  3. REST: `GET /api/bank/general-ledger` → 200 + `GeneralLedgerResponse` (same fields). Screen: `GET /bank/general-ledger`, one table (one row per currency, a total row with debits = credits and FX income), an empty state, link in the administrator's header.
  4. backend-dev and web-dev review and agree on it.
- **Acceptance criteria:**
  - [ ] Contract agreed and frozen in a commit; `./mvnw verify` compiles against the new types.

### [ ] T1 — Market value and margin earned of a quote (~5 min)

- **Side:** back
- **Layer:** domain
- **Files:** `CurrencyQuote.java`, `CurrencyQuoteTests.java`
- **Depends on:** T0
- **What to do:**
  1. `marketValue()` = `marketRate.convert(originalAmount)`; `marginEarned()` = market value − converted amount (R40).
- **Acceptance criteria:**
  - [ ] Tests: 100 GBP at 1.17 with 0.5 % → 117.00 €, 116.42 €, 0.58 €; a zero margin gives 0.00 €; market value = converted + margin for several amounts (never negative).

### [ ] T2 — `CurrencyExchanged` event (~10 min)

- **Side:** back
- **Layer:** domain (+ registration in `adapter.out.event`)
- **Files:** `CurrencyExchanged.java`, `CurrencyQuote.java`, `CurrencyQuoteTests.java`, `DomainEventTypes.java`
- **Depends on:** T1
- **What to do:**
  1. `record CurrencyExchanged(UUID accountId, UUID quoteId, MonetaryAmount original, BigDecimal marketRate, BigDecimal appliedRate, MonetaryAmount marketValue, MonetaryAmount converted, MonetaryAmount marginEarned, Instant occurredOn) implements DomainEvent`, with the compact constructor checking market value = converted + margin.
  2. `CurrencyQuote.redeem` records it at `now`; `pullDomainEvents()` like `CheckingAccount`. A failed redemption records nothing; `reconstitute` starts with no events.
  3. Register it in `DomainEventTypes` (the existing test fails otherwise).
- **Acceptance criteria:**
  - [ ] Tests: a redemption records one event with the right figures; a rejected one (expired, redeemed, another account) records none.
  - [ ] The outbox JSON round trip of the event passes.

### [ ] T3 — Publish the quote's event with the deposit (~10 min)

- **Side:** back
- **Layer:** application
- **Files:** `AccountChanges.java`, `ForeignCurrencyDepositService.java`, `ForeignCurrencyDepositServiceTests.java`
- **Depends on:** T2
- **What to do:**
  1. `AccountChanges.collect(List<DomainEvent>)` adds a batch to publish at the end of the unit, in order.
  2. `deposit` collects `quote.pullDomainEvents()` after saving the quote: `CurrencyExchanged` then `MoneyDeposited`.
- **Acceptance criteria:**
  - [ ] Test: a converted deposit publishes `CurrencyExchanged` and `MoneyDeposited`; a failed one publishes nothing.

### [ ] T4 — Chart of accounts, journal line and journal entry (~10 min)

- **Side:** back
- **Layer:** domain
- **Files:** `LedgerAccount.java`, `EntrySide.java`, `JournalLine.java`, `JournalEntry.java`, `JournalEntryTests.java`
- **Depends on:** T0
- **What to do:**
  1. `enum LedgerAccount { FOREIGN_CURRENCY_POSITION(ASSET), CUSTOMER_DEPOSITS(LIABILITY), FX_INCOME(INCOME) }`; `enum EntrySide { DEBIT, CREDIT }`.
  2. `record JournalLine(LedgerAccount account, EntrySide side, MonetaryAmount amount, Optional<MonetaryAmount> foreignAmount)`: positive amount in EUR.
  3. `JournalEntry`: private constructor, `reconstitute(...)`, accessors in record style, equality by id; R38 checked on creation and on reconstitution.
- **Acceptance criteria:**
  - [ ] Tests: an unbalanced entry, a single line, a non-positive amount and a line in another currency are rejected; a balanced one is accepted.

### [ ] T5 — Entry for a currency exchange (~5 min)

- **Side:** back
- **Layer:** domain
- **Files:** `JournalEntry.java`, `JournalEntryTests.java`
- **Depends on:** T2, T4
- **What to do:**
  1. `JournalEntry.forCurrencyExchange(CurrencyExchanged)` (R39): id new, source = quote id, account id, booked at the event's instant, three lines (two if the margin is zero).
- **Acceptance criteria:**
  - [ ] Tests: the example of the goal gives 117.00 debit / 116.42 + 0.58 credit and keeps 100 GBP on the position line; a zero margin gives two lines.

### [ ] T6 — General ledger report (~10 min)

- **Side:** back
- **Layer:** domain
- **Files:** `GeneralLedgerReport.java`, `GeneralLedgerReportTests.java`
- **Depends on:** T5
- **What to do:**
  1. `GeneralLedgerReport.of(Collection<JournalEntry>)`: per foreign currency (foreign amount, market value, customer deposits, margin, number of exchanges) and the ledger total (debits, credits, FX income, entries).
- **Acceptance criteria:**
  - [ ] Tests: two GBP and one USD exchange give two rows and totals with debits = credits; no entries give an empty report with zero totals.

### [ ] T7 — Persistence of journal entries (~10 min)

- **Side:** back
- **Layer:** adapter.out (persistence)
- **Files:** `JournalEntryRepository.java` (port), `V5__general_ledger.sql` (tables only), `JournalEntryEntity`, `JournalLineEntity`, `JournalEntryJpaRepository`, `JournalEntryMapper`, `JpaJournalEntryRepository`, `JpaJournalEntryRepositoryTests.java`
- **Depends on:** T4
- **What to do:**
  1. Port: `save`, `existsForSource(UUID)`, `findAll()`.
  2. `journal_entry(id uuid pk, source_id uuid unique, account_id uuid, kind varchar, booked_at timestamptz)`; `journal_line(entry_id fk, line_no, ledger_account, side, amount numeric(19,2), currency, foreign_amount numeric(19,4) null, foreign_currency null)`, the foreign pair both or neither (check).
- **Acceptance criteria:**
  - [ ] Tests: save and reload an entry with its lines; `existsForSource`; a second entry with the same source is rejected by the unique index.

### [ ] T8 — Backfill of earlier exchanges in V5 (~10 min)

- **Side:** back
- **Layer:** adapter.out (persistence)
- **Files:** `V5__general_ledger.sql`, `GeneralLedgerBackfillMigrationTests.java`
- **Depends on:** T7
- **What to do:**
  1. `insert … select` from `currency_quote where redeemed`: the entry and its two or three lines, as described in *Context*.
  2. The test migrates to V4 with Flyway's `target`, inserts redeemed and unredeemed quotes, migrates to V5 and reloads the entries through the repository (so R38 is checked on reconstitution).
- **Acceptance criteria:**
  - [ ] Test: one entry per redeemed quote, none for unredeemed ones, balanced, with the margin of the example.
  - [ ] Runs on H2 (PostgreSQL mode); the SQL uses no database-specific function.

### [ ] T9 — Booking service, query and listener (~10 min)

- **Side:** back
- **Layer:** application · config
- **Files:** `GeneralLedgerService.java`, `GeneralLedgerListener.java`, `GeneralLedgerConfiguration.java`, `GeneralLedgerServiceTests.java`
- **Depends on:** T3, T6, T7
- **What to do:**
  1. `book(CurrencyExchanged)`: skips if `existsForSource`, otherwise saves `JournalEntry.forCurrencyExchange`.
  2. `summary(Caller)`: `ForbiddenOperationException` for a non-administrator; maps `GeneralLedgerReport` to the contract's views.
  3. Listener `@EventListener` on `CurrencyExchanged` (joins the relay's transaction); wiring in `config`.
- **Acceptance criteria:**
  - [ ] Tests: booking twice saves one entry; a customer is rejected; the administrator gets the totals.

### [ ] T10 — End to end through the outbox (~10 min)

- **Side:** back
- **Layer:** tests (integration)
- **Files:** `GeneralLedgerIntegrationTests.java`
- **Depends on:** T9
- **What to do:**
  1. A converted deposit, then `OutboxRelay.relayPending()`: one balanced entry; the event delivered again (row marked pending) books nothing more.
- **Acceptance criteria:**
  - [ ] Test green with the fake exchange-rate provider; `OutboxDeliveryTests` still green.

### [ ] T11 — REST endpoint (~10 min)

- **Side:** back
- **Layer:** adapter.in (rest)
- **Files:** `GeneralLedgerController.java`, `GeneralLedgerResponse.java`, `ApiSecurityConfig.java`, `GeneralLedgerControllerTests.java`
- **Depends on:** T9
- **What to do:**
  1. `GET /api/bank/general-ledger` → 200 + `GeneralLedgerResponse`; `/api/bank/**` `hasRole("ADMIN")`.
- **Acceptance criteria:**
  - [ ] Tests: administrator 200 with the totals; customer 403; no token 401.

### [ ] T12 — OpenAPI and changelog (~5 min)

- **Side:** back
- **Layer:** docs
- **Files:** `docs/api/openapi.yaml`, `docs/api/CHANGELOG.md`
- **Depends on:** T11
- **What to do:**
  1. Path, `GeneralLedgerResponse` schema with examples, 401/403; `info.version` 2.6.0 → **2.7.0** (only additions, ADR 0014); changelog entry.
- **Acceptance criteria:**
  - [ ] `npx @redocly/cli lint docs/api/openapi.yaml` without errors; `oasdiff breaking` finds nothing; `node scripts/check-contract-version.mjs` passes.

### [ ] T13 — Web controller (~10 min)

- **Side:** web
- **Layer:** adapter.in (web)
- **Files:** `GeneralLedgerWebController.java`, `WebSecurityConfig.java`, `GeneralLedgerWebControllerTests.java`
- **Depends on:** T0
- **What to do:**
  1. `GET /bank/general-ledger` against a stub of `GeneralLedgerQueries`; `/bank/**` `hasRole("ADMIN")`; htmx navigation like the other screens.
- **Acceptance criteria:**
  - [ ] Tests: administrator 200 with the model; customer 403 page; anonymous redirected to login.

### [ ] T14 — Screen and texts (~10 min)

- **Side:** web
- **Layer:** adapter.in (web)
- **Files:** `templates/bank/general-ledger.html`, `messages*.properties` (es, en, ca, eu)
- **Depends on:** T13
- **What to do:**
  1. One table: currency, foreign amount, market value, customer deposits, margin earned, exchanges; a total row (debits, credits, FX income); an empty state. Amounts with `WebFormat.money` per language.
  2. Texts first in Spanish, then translated (ADR 0029); `TemplatesTextTests` stays green.
- **Acceptance criteria:**
  - [ ] Test: the rendered page shows the GBP row and the totals; with no entries, the empty-state message.

### [ ] T15 — Header link for the administrator (~5 min)

- **Side:** web
- **Layer:** adapter.in (web)
- **Files:** `fragments/layout.html`, `messages*.properties`, a web test
- **Depends on:** T14
- **What to do:**
  1. «Libro mayor» in the header only for `ADMIN`.
- **Acceptance criteria:**
  - [ ] Test: the administrator sees the link; a customer does not.

### [ ] T16 — Integration of both sides (~5 min)

- **Side:** both
- **Layer:** tests
- **Files:** `GeneralLedgerIntegrationTests.java`
- **Depends on:** T10, T11, T15
- **What to do:**
  1. With the real service: after a converted deposit and the relay, `GET /bank/general-ledger` as the administrator shows the GBP row with 0.58 €, and the REST response carries the same figures.
- **Acceptance criteria:**
  - [ ] Test green; `./mvnw verify` green.

### [ ] T17 — Documentation (~10 min)

- **Side:** both
- **Layer:** docs
- **Files:** `docs/adr/0033-general-ledger.md`, `docs/dominio/glosario.md`, `docs/arquitectura/threat-model.md`, `docs/arquitectura/fase-2-hexagonal.md`, `docs/ia/*`
- **Depends on:** T16
- **What to do:**
  1. ADR 0033: double entry kept in EUR, fed by the event through the outbox (eventual consistency), idempotency by source, chart of accounts as an enum, backfill in V5; alternatives (an income ledger only, booking in the deposit's unit of work, a multi-currency ledger).
  2. Glossary: R38-R41 with their tests and the new terms. Threat model: the new admin-only data (`/api/bank/**`, `/bank/**`). Phase 2 design: the general ledger.
  3. Project status, `decisiones.md`, `pendientes.md` (SQL aggregate, booking the other movements), `historial.md`.
- **Acceptance criteria:**
  - [ ] Every rule in the glossary names a test that exists.

## Global acceptance criteria

**Specific:**

- [ ] Each converted deposit ends up as exactly one balanced journal entry (debits = credits), also when the outbox delivers the event twice.
- [ ] The redeemed quotes from before V5 have their entries after the migration.
- [ ] Only the administrator sees the general ledger: on the web and through `GET /api/bank/general-ledger`, as totals per currency and the ledger total.

**Fixed:**

- [ ] All tasks and their criteria are checked.
- [ ] `./mvnw verify` ends in `BUILD SUCCESS` (JUnit + ArchUnit).
- [ ] `./mvnw spring-boot:run` starts and `GET /actuator/health` returns `{"status":"UP"}`.
- [ ] The phase architecture is respected (hexagonal: dependencies point to the hexagon), verified by ArchUnit.
- [ ] The domain only depends on the JDK (rule D1, which also rejects Lombok; ADR 0009 and 0026), verified by ArchUnit.
- [ ] New tests follow `src/test/CLAUDE.md` (method name in English camelCase + `@DisplayName` in Spanish).
- [ ] No dependencies added beyond the planned ones (or justified in an ADR).
- [ ] If the API changes: `docs/api/openapi.yaml` reflects it with `info.version` bumped per ADR 0014 and an entry in `docs/api/CHANGELOG.md`, `npx @redocly/cli lint docs/api/openapi.yaml` has no errors and `node scripts/contract-test.mjs` passes.
- [ ] Any new business term is in `docs/dominio/glosario.md`.
- [ ] Documentation written or changed by this plan is in English.
- [ ] Project status updated: issue status and next step in `docs/ia/estado-del-proyecto.md` (kept short), new decisions in `decisiones.md`, pending items in `pendientes.md` and a row in `historial.md`.

## Risks and open questions

- **Partial ledger.** Only exchanges are booked, so *Customer deposits* is not the customers' total balance. Proposed: say it on the screen («solo cambios de divisa») and leave booking every movement for a later issue.
- **Eventual consistency.** The entry appears a few seconds after the deposit (relay every 2 s). A failed delivery after `maxAttempts` leaves an exchange without an entry; it stays in the outbox as failed, like any other event.
- **Backfill approximations.** `booked_at` is the quote instant, not the redemption instant; the margin assumes EUR accounts with two decimals (true today).
- **Report in memory.** `findAll` + fold in the domain; with many entries it should become a SQL aggregate (noted in `pendientes.md`).
- **Diagram.** If ADR 0033 or the phase 2 design gets a diagram, it is shown to the user before committing it.
