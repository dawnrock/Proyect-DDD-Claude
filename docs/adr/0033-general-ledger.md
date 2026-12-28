# 0033 · Double-entry general ledger fed by the domain events

- **Status:** accepted · 2026-12-07
- **Issue:** #259 · **Contract:** `docs/contracts/general-ledger.md` · **Related:** [ADR 0021](0021-domain-event-outbox.md), [0030](0030-threat-model.md), [0032](0032-exchange-rate-provider.md)

## Context

Since #257 a customer can pay pounds, dollars or Swiss francs into a euro account at a quoted rate, market rate × (1 − margin). What monA Bank earns with that margin was recorded nowhere: it could only be deduced from `currency_quote`. The user asked to book it as the bank's income, the way double-entry bookkeeping does it, and decided (2026-12-06) that:

- the ledger is a **full double-entry** one, not only an income ledger;
- it books **every movement of money** from now on, and the earlier ones are rebuilt, so the customers' deposits in the ledger always equal the accounts' balances;
- the **administrator is its manager**: only they see it, on the web and through the REST API, as totals per currency and the ledger total.

## Decision

- **A ledger in EUR.** Every account is in EUR (accounts in another currency are out of scope since #257), so every journal line is in EUR. The foreign-currency position line also keeps the foreign amount, which gives the totals per currency. A line in another currency is rejected.
- **Chart of accounts as an enum** (`LedgerAccount`), not a table: `CASH` and `FOREIGN_CURRENCY_POSITION` (assets), `CUSTOMER_DEPOSITS` (liability), `FX_INCOME` (income). Adding one is a code change, reviewed like any other.
- **`JournalEntry` is an aggregate** in `domain.model`: id, source (`JournalSource`, the event kind and the id of the transaction or quote), the customer account it concerns, booked at, and its lines (`JournalLine`: account, debit or credit, amount, optional foreign amount). Invariants (R38): at least two lines, positive amounts in EUR, debits = credits. It is built with `forDeposit`, `forWithdrawal` and `forCurrencyExchange`, and checked again on `reconstitute`.
- **One entry per event, each against cash** (R39, R42). A deposit debits cash and credits customer deposits; a withdrawal the reverse. A currency exchange debits the position at market value and credits cash with the converted amount and FX income with the margin earned. The converted deposit that follows is an ordinary deposit, so cash nets to zero, and so does a transfer (a withdrawal and a deposit). The events do not change shape.
- **The quote records `CurrencyExchanged`** when it is redeemed: it is the one that knows the market rate, the margin and its own id. `ForeignCurrencyDepositService` publishes it in the same unit of work as `MoneyDeposited`. **Margin earned (R40)** = original at the market rate, rounded to the account currency's digits, minus the converted amount. It is never negative, and it makes the entry balance exactly.
- **Fed through the outbox** (ADR 0021): `GeneralLedgerListener` (`application.listener`) books the three events in the relay's transaction, so the ledger is **eventually consistent** with the accounts (a few seconds). **Idempotent:** the service checks `existsFor(source)`, and `journal_entry` has a unique index on `(source_kind, source_id)`. A second delivery books nothing; a race fails on the index, and the retry finds the entry.
- **Reconciliation.** The summary puts the balance of customer deposits next to the sum of the accounts' balances (`reconciled`). They only differ while a movement waits in the outbox, or if its delivery failed for good.
- **Backfill in Flyway V5.** One entry per approved row of `account_transaction` and one per redeemed `currency_quote`, with `id = source_id` (no UUID function, the same SQL for PostgreSQL and H2). An exchange is booked at the quote's instant (the redemption instant was not stored), and its margin assumes EUR with two decimals (true today).
- **Admin only (R41).** `/bank/**` and `/api/bank/**` require `ADMIN`, and `GeneralLedgerService.summary` checks `caller.admin()` again (`ForbiddenOperationException.viewGeneralLedger()`, 403).
- **The report is folded in the domain** (`GeneralLedgerReport.of(entries)`) from every entry: easy to test, fine for a practice project.

## Consequences

- The bank knows what it earns with each exchange, and its books balance by construction.
- A movement appears in the ledger a few seconds after it happens. A delivery that fails five times leaves the movement without its entry, visible as a reconciliation difference. Since #298 the page also lists the undelivered events, the administrator can retry them, and the relay alerts by Telegram ([ADR 0021](0021-domain-event-outbox.md), amendment).
- The summary reads every entry and every account; with many of them it should become a SQL aggregate (`pendientes.md`).
- Manual entries (#260), revaluing the foreign-currency position at the day's rate (#261) and closing periods are left for later.

## Alternatives considered

- **An FX income ledger only** (one row per exchange with its margin): simpler, but it does not balance anything, and the user asked for double entry.
- **Booking in the accounts' unit of work:** strongly consistent, but it couples accounting to every use case that moves money; the outbox already guarantees that a committed movement's event is not lost.
- **Events that carry their origin** (transfer, converted deposit), to book a transfer as one customer-to-customer entry: more faithful, but it changes three events and their stored JSON for no difference in the balances.
- **A multi-currency ledger** (lines in their own currency, balanced per currency): needed with accounts in several currencies, which do not exist.
