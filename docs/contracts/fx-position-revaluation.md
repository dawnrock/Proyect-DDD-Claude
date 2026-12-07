# Contract: revaluation of the foreign-currency position

- **Issue:** [#261](https://github.com/dawnrock/Proyect-DDD-Claude/issues/261) · **Plan:** `docs/plans/2026-12-07-fx-position-revaluation.md`
- **Status:** frozen in commit b0eccc5
- **Agreed by:** backend-dev, web-dev (one round; the lead merged both reviews, text only, and then moved `revalue` to its own port `RevaluationCommands` for PMD's coupling limit; both agreed in a second round)

Builds on the frozen contracts of #259 (`general-ledger.md`) and #260 (`manual-journal-entries.md`): `GeneralLedgerQueries.summary`, `GeneralLedgerCommands`, the `/bank/**` and `/api/bank/**` security (`ADMIN`), the web 403 page, `ErrorMessages`, the `ProblemDetail` with `code` and the 503 of an unavailable exchange-rate provider (`ExchangeRateUnavailableException`, #257) are reused as they are. How a revaluation is computed, stored and made idempotent (R45, R46, V7, the scheduler) is internal to the back side.

## Application service

Phase 2: a new input port `RevaluationCommands`, implemented by a new `RevaluationService` (bean in `GeneralLedgerConfiguration`). In this commit it throws `UnsupportedOperationException`; backend-dev implements it in T5, with the constructor it needs (journal, exchange-rate provider, unit of work, clock). It is not one more operation of `GeneralLedgerCommands`: `GeneralLedgerService` is already at PMD's coupling limit, and revaluation has collaborators of its own (the lead's decision while freezing the contract).

```java
public interface RevaluationCommands {
    // Admin only (R41). Asks every rate first, outside any unit of work; if the provider cannot answer, books
    // nothing and throws ExchangeRateUnavailableException. Otherwise books one entry per currency with a difference
    // (R45), at most one per currency and rate date (R46), each in its own unit of work. A pair the provider does
    // not publish is reported as NO_RATE and skipped; the rest are still booked.
    // Throws ForbiddenOperationException.revalue(), ExchangeRateUnavailableException.
    RevaluationResult revalue(Caller caller);
}
```

`GeneralLedgerCommands` is unchanged. `GeneralLedgerQueries` is unchanged too; `summary` fills the new fields below. The daily scheduler (back side, T6) calls `revalue(Caller.system())`; the web controller (T9) and the REST controller (T7) depend on `RevaluationCommands`.

## Commands (input)

None: `revalue` only takes the `Caller`.

## Views (output)

| View (`record`) | Field | Type | Notes |
| --------------- | ----- | ---- | ----- |
| `RevaluationResult` | `currencies` | `List<CurrencyRevaluation>` | one per foreign currency with a position (non-zero foreign balance or booked value), sorted by currency code; empty without any |
| | `booked()` | `long` (method) | how many have status `BOOKED` |
| `CurrencyRevaluation` | `currency` | `String` | ISO 4217 |
| | `rate` | `Optional<BigDecimal>` | EUR per unit of `currency`; empty only with `NO_RATE` (the provider answered but does not publish the pair; an unreachable provider is the 503, not `NO_RATE`) |
| | `rateDate` | `Optional<LocalDate>` | date of the rate; empty only with `NO_RATE` |
| | `difference` | `BigDecimal` | EUR booked by this pass, signed (gain > 0, loss < 0), 2 decimals; `0.00` unless `BOOKED` |
| | `status` | `String` | `BOOKED`, `UNCHANGED`, `ALREADY_REVALUED`, `NO_RATE` (constants and `STATUSES` in the record) |
| `CurrencyLedgerTotals` (#259, three new components at the end) | `revaluation` | `BigDecimal` | EUR, accumulated difference of this currency's revaluations, signed; already inside `ledgerValue`; `0` for EUR and a currency never revalued |
| | `lastRevaluationRate` | `Optional<BigDecimal>` | rate of the last revaluation; empty if never revalued |
| | `lastRevaluationDate` | `Optional<LocalDate>` | date of that rate; empty if never revalued |
| `LedgerTotals` (#259, two new components before `entries`) | `unrealizedFxGains` | `BigDecimal` | balance of unrealized FX gains (credit-normal) |
| | `unrealizedFxLosses` | `BigDecimal` | balance of unrealized FX losses (debit-normal) |

Both totals records keep their previous constructor (without the new components, which default to zero and empty), so the #259 and #260 call sites compile unchanged. A revaluation entry counts in the `operations` of its currency's row, so `total.entries` stays the sum of `operations`. Revaluations never touch customer deposits: `reconciled()` (R42) is unchanged. The two new ledger accounts are not in `ManualLineCommand.ACCOUNTS`: only revaluations move them.

## Errors

| Exception | When | Web (what the user sees) | REST (status + `ProblemDetail.code`) |
| --------- | ---- | ------------------------ | ------------------------------------ |
| `ForbiddenOperationException.revalue()` (`error.forbidden.revaluation`) | a customer (defence in depth: security already filters the paths) | the 403 page | 403 |
| `ExchangeRateUnavailableException` (`error.exchange-rate.unavailable`) | the provider cannot give every rate; nothing booked | back to the ledger page with the message as an error notice | 503 (the existing `ExchangeRateRestExceptionHandler`) |

`error.forbidden.revaluation` is in the four bundles with this commit; `error.exchange-rate.unavailable` already was.

## REST (fragment of `docs/api/openapi.yaml`)

| Method and path | Request | Response |
| --------------- | ------- | -------- |
| `POST /api/bank/general-ledger/revaluations` | no body | 200 + `RevaluationResult` (`currencies[]` of `currency`, `rate`, `rateDate`, `difference`, `status`; `rate` and `rateDate` omitted when empty) · 401 · 403 · 503 |
| `GET /api/bank/general-ledger` (#259) | — | `CurrencyLedgerTotals` gains `revaluation`, `lastRevaluationRate`, `lastRevaluationDate` (the last two omitted when empty); `LedgerTotals` gains `unrealizedFxGains`, `unrealizedFxLosses` |

Omitted when empty: the REST responses use nullable fields with `@JsonInclude(NON_NULL)` (Jackson 3 writes an empty `Optional` as `null`), as `ManualEntryResponse` does.

200 and not 201: a pass may book nothing, and there is no single resource to point to. The path and schemas are in `openapi.yaml` with this commit; the `info.version` bump (2.9.0), the changelog and `schemathesis.toml` (503 for the new operation) come with T8.

## Screens (web)

| Path | Uses | Shows |
| ---- | ---- | ----- |
| `GET /bank/general-ledger` (#259) | `summary(caller)` | On each foreign-currency row, the accumulated revaluation (`revaluation`) and the last rate and its date, or «Sin revalorizar»; the EUR row shows neither. In «Cuentas del banco», unrealized FX gains and losses. A «Revalorizar ahora» button (a form with CSRF) |
| `POST /bank/general-ledger/revaluations` | `RevaluationCommands.revalue(caller)` | redirect to `/bank/general-ledger` with a success notice: how many currencies were revalued (`booked() > 0`); otherwise no foreign-currency position (`currencies()` empty) or nothing changed; plus, when any currency has status `NO_RATE`, a notice naming those currencies; `ExchangeRateUnavailableException`: redirect with the message as an error notice; a customer: the 403 page |

Screen texts and notices are web-dev's (T10), first in Spanish and then in en, ca and eu (ADR 0029). The page never calls the provider: the last rate comes from the stored revaluation (the user's decision, 2026-12-07).

## Changes

<!-- Each renegotiation: date, who asked, what changed and why. -->

- —
