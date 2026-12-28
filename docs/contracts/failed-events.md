# Contract: undelivered events

- **Issue:** [#298](https://github.com/dawnrock/Proyect-DDD-Claude/issues/298) · **Plan:** `docs/plans/2026-12-28-failed-events.md`
- **Status:** frozen in commit 6f4684d5
- **Agreed by:** one implementer for both sides, by the user's decision of 2026-12-28 (the web side is one task of nine)

The `/bank/**` security (`ADMIN`), the web 403 page, `ErrorMessages` and the notices of the ledger page are reused from `general-ledger.md` (#259) as they are. How the outbox waits, counts and alerts is internal to the back side.

An **undelivered event** has failed at least once and has not been delivered: it either waits for its next attempt («retrying») or has used them all up («failed»). An event that has just been stored and has not failed is not one.

## Application service

Phase 2: two input ports, implemented by `FailedEventService` (bean in `GeneralLedgerConfiguration`).

```java
public interface FailedEventQueries {
    FailedEventsSummary failedEvents(Caller caller);   // how many, and the latest ones
}

public interface FailedEventCommands {
    int retryFailedEvents(Caller caller);              // puts every undelivered event back in the queue; how many
}
```

## Commands (input)

None: `retryFailedEvents` only takes the `Caller` and always covers all of them.

## Views (output)

| View (`record`) | Field | Type | Notes |
| --------------- | ----- | ---- | ----- |
| `FailedEventsSummary` | `failed` | `long` | used up their attempts |
| | `retrying` | `long` | failed at least once, waiting for the next attempt |
| | `latest` | `List<FailedEventSummary>` | of both groups, newest first, at most 20 |
| | `none()` | `boolean` (method) | nothing undelivered |
| `FailedEventSummary` | `type` | `String` | logical name: `MoneyDeposited`, `MoneyWithdrawn`… |
| | `accountId` | `UUID` | the account it happened in |
| | `occurredOn` | `Instant` | |
| | `nextAttemptAt` | `Optional<Instant>` | empty when it used up its attempts |

The cause of the failure is not in the view: it is an internal message (ADR 0029) and stays in the log and in the database.

## Errors

| Exception | When | Web (what the user sees) | REST |
| --------- | ---- | ------------------------ | ---- |
| `ForbiddenOperationException.manageFailedEvents()` (`error.forbidden.failed-events`) | a customer (defence in depth: security already filters the paths) | the 403 page | — |

## REST

None: `docs/api/openapi.yaml` does not change.

## Screens (web)

| Path | Uses | Shows |
| ---- | ---- | ----- |
| `GET /bank/general-ledger` (#259) | `failedEvents(caller)` | Only if `!none()`: how many failed and how many are being retried, the latest ones and the button «Reintentar» |
| `POST /bank/general-ledger/failed-events/retry` | `retryFailedEvents(caller)` | redirect to the page with a notice: how many go back to the queue, or that there was nothing to retry |

## Changes

<!-- Each renegotiation: date, who asked, what changed and why. -->

- —
