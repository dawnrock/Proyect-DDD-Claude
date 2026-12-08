# 0035 · Revaluation of the foreign-currency position

- **Status:** accepted · 2026-12-07
- **Issue:** #261 · **Contract:** `docs/contracts/fx-position-revaluation.md` · **Related:** [ADR 0032](0032-exchange-rate-provider.md), [0033](0033-general-ledger.md), [0034](0034-manual-journal-entries.md)

## Context

Since #259 the general ledger keeps the bank's position in each foreign currency, valued in euros at the rate of the day of each exchange. Rates move every day, so the booked value drifts from what the position is worth: the bank has an unrealized FX gain or loss that appears nowhere. The user decided (2026-12-07) that:

- the difference goes to **two accounts**, unrealized FX gains and unrealized FX losses;
- the administrator revalues from the **web and REST**, and a **daily pass at 17:00 Madrid time** (after the ECB publishes) does it on its own;
- the ledger screen shows the **last revaluation**: opening it never calls the provider.

## Decision

- **A revaluation is a journal entry.** `JournalEntry.forRevaluation(revaluation, foreignBalance, bookedValue, bookedAt)` books the difference between the foreign balance at the day's rate (rounded HALF_UP to cents) and the booked value: a gain debits the position and credits `UNREALIZED_FX_GAINS`; a loss debits `UNREALIZED_FX_LOSSES` and credits the position; no difference, no entry (R45). The position line carries no foreign amount: the pounds held do not change, only their euro value. Revaluations never touch customer deposits, so the reconciliation (R42) holds.
- **It stores its rate.** The value object `Revaluation(currency, rate, rateDate)` is stored with the entry (Flyway V7, with a check constraint that requires it exactly on `REVALUATION` entries), so the report shows the accumulated revaluation and the last rate and date of each currency without calling the provider.
- **Idempotent by rate date (R46).** The source is `(REVALUATION, UUID.nameUUIDFromBytes("REVALUATION:<currency>:<rate date>"))`. A second pass with the same rate (a weekend, a holiday, the button after the daily pass) finds the source booked and reports `ALREADY_REVALUED`; a race between two passes ends on the unique source index of #259 and is reported the same way.
- **Rates first, nothing half-booked.** `RevaluationService` asks every rate before booking, outside any unit of work (ADR 0032). If the provider cannot answer, nothing is booked: a 503 in REST, an error notice on the web, a warning in the scheduler, which tries again the next day. A pair the provider does not publish is reported as `NO_RATE` and the other currencies are still booked. Each currency is booked in its own unit of work.
- **Its own input port.** `RevaluationCommands` is separate from `GeneralLedgerCommands`: revaluation has its own collaborators (the provider), and `GeneralLedgerService` was already at PMD's coupling limit.
- **Administrator only (R41).** The daily pass calls it as `Caller.system()`, an administrator. One audit log line per pass; it is not a security event (as ADR 0034).

## Consequences

- The ledger shows what the position is worth at the last published rate, and its income and expenses show the unrealized result.
- The value can be at most one business day old while the service runs at 17:00; within the day it does not follow the market. Pounds that come in after the day's revaluation are not revalued again until the next rate date, which loses nothing: an exchange is booked at that same day's market rate.
- **On Render's free plan the daily pass may not run.** The service sleeps when idle, and `@Scheduled` neither runs while it sleeps nor catches up when it wakes. The user decided (2026-12-08, #267 closed as not planned) not to catch up on startup nor wake the service from outside: on Render the administrator revalues with «Revalorizar ahora» when they sign in. The daily pass still runs whenever the service is awake at 17:00.
- A rate with a date earlier than the last revaluation would be booked as a revaluation back to that rate. The provider gives the latest rate, so it does not happen today; a guard is left in `pendientes.md`.
- The REST contract grows to 2.9.0 (one operation and new fields, only additions).
- A wrong rate from the provider is booked; the next revaluation corrects it, because each one brings the booked value to the day's rate whatever happened before.

## Alternatives considered

- **One net account for gains and losses:** simpler, but hides how much was won and lost; the user chose two.
- **Reversing each revaluation the next day:** the classic accounting practice, but doubles the entries; since each revaluation brings the value to the day's rate, the difference already accumulates correctly.
- **Live values on the screen:** opening the ledger would call the provider every time and show a value nobody booked.
