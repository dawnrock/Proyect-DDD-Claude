# Contract: double-entry general ledger

- **Issue:** [#259](https://github.com/dawnrock/Proyect-DDD-Claude/issues/259) · **Plan:** in [#259](https://github.com/dawnrock/Proyect-DDD-Claude/issues/259)
- **Status:** frozen at `aaaf94f`
- **Agreed by:** backend-dev, web-dev (rounds: 1; both agreed with clarifications that did not conflict; the teammates could not message each other, so the lead merged both reviews)

Builds on the frozen contracts of #6 (`deposits-withdrawals.md`), #7 (`money-transfers.md`), #224 (`internationalization.md`) and #257 (`foreign-currency-deposit.md`): `Caller`, `ForbiddenOperationException`, the web 403 page, `ErrorMessages` and the `ProblemDetail` with `code` are reused as they are. Booking the entries (events → journal entries) is internal to the back side and is not part of this contract: the web only reads the summary.

## Application service

Phase 2: a new input port `GeneralLedgerQueries`, implemented by `GeneralLedgerService` (no Spring annotations; `config.GeneralLedgerConfiguration` builds it). In this commit the service is a stub that throws `UnsupportedOperationException`; backend-dev gives it its collaborators in T9.

```java
public interface GeneralLedgerQueries {
    // Admin only (R41): totals per currency and the ledger total, with customer deposits next to the sum of the
    // checking accounts' balances (R42). Throws ForbiddenOperationException.viewGeneralLedger() otherwise.
    GeneralLedgerSummary summary(Caller caller);
}
```

## Commands (input)

None: the query only takes the `Caller`.

## Views (output)

| View (`record`) | Field | Type | Notes |
| --------------- | ----- | ---- | ----- |
| `GeneralLedgerSummary` | `ledgerCurrency` | `String` | ISO 4217; today always `EUR` |
| | `currencies` | `List<CurrencyLedgerTotals>` | the ledger currency first, then the others by code; empty with no entries (then `total` is all zeros) |
| | `total` | `LedgerTotals` | |
| `CurrencyLedgerTotals` | `currency` | `String` | ISO 4217 |
| | `amountIn` | `BigDecimal` | in that currency. Ledger currency: deposits (transfers and converted deposits included). Another currency: amount received in exchanges |
| | `amountOut` | `BigDecimal` | in that currency. Ledger currency: withdrawals (transfers included). Another currency: `0` |
| | `ledgerValue` | `BigDecimal` | in the ledger currency. Ledger currency: `amountIn − amountOut`. Another currency: value at the market rate of each exchange |
| | `marginEarned` | `BigDecimal` | in the ledger currency, margin of the exchanges (R40); `0` for the ledger currency |
| | `operations` | `long` | number of journal entries of that currency: the ledger-currency row counts the deposit and withdrawal entries, and each exchange entry counts in the row of its foreign currency, so `total.entries` is the sum of `operations` |
| `LedgerTotals` | `debits`, `credits` | `BigDecimal` | sums of every entry; always equal (R38) |
| | `cash` | `BigDecimal` | balance of cash (EUR) |
| | `foreignCurrencyPosition` | `BigDecimal` | balance of the foreign-currency position |
| | `customerDeposits` | `BigDecimal` | balance of customer deposits |
| | `accountBalances` | `BigDecimal` | sum of the balances of every checking account |
| | `fxIncome` | `BigDecimal` | balance of FX income (the margin earned) |
| | `entries` | `long` | number of journal entries |
| | `reconciled()` | `boolean` (method) | `customerDeposits == accountBalances` (R42); false for the seconds a movement waits in the outbox |

`accountBalances` is the sum of `currentBalance()` of every account from `CheckingAccountRepository.findAll()` (every account is in EUR). Amounts have the ledger currency's (or, for `amountIn`/`amountOut` of another currency, that currency's) digits. Views never expose `JournalEntry` or the ledger accounts.

## Errors

| Exception | When | Web (what the user sees) | REST (status + `ProblemDetail`) |
| --------- | ---- | ------------------------ | ------------------------------- |
| `ForbiddenOperationException.viewGeneralLedger()` (`error.forbidden.general-ledger`) | caller is not an administrator (defence in depth: security already filters the paths) | the 403 page | 403, `code: error.forbidden.general-ledger` |
| — (Spring Security) | `/bank/**` or `/api/bank/**` without the `ADMIN` role | the 403 page; anonymous → login | 403 (`ApiErrorResponses`: a forbidden `/api/bank/**` maps to `viewGeneralLedger()`); no token → 401 |

The message `error.forbidden.general-ledger` is already in the four bundles (es, en, ca, eu).

## REST (fragment of `docs/api/openapi.yaml`)

| Method and path | Request | Response |
| --------------- | ------- | -------- |
| `GET /api/bank/general-ledger` | — | 200 + `GeneralLedger` (`ledgerCurrency`, `currencies[]`, `total` with the fields of `LedgerTotals` and `reconciled`) · 401 · 403 |

The Java response is `GeneralLedgerResponse`, its own `record` whose `total` carries `reconciled` as a component (Jackson serializes record components, not methods); its OpenAPI schema is `GeneralLedger`. A forbidden `/api/bank/**` gets `viewGeneralLedger()` in `ApiErrorResponses` (today any other path gets `openAccounts()`).

Tag `bank`. The path and the schemas `GeneralLedger`, `CurrencyLedgerTotals` and `LedgerTotals` are in `openapi.yaml` with this commit; the `info.version` bump (2.7.0) and the changelog come with T12. `ApiSecurityConfig`: `/api/bank/**` → `hasRole("ADMIN")`.

## Screens (web)

| Path | Uses | Shows |
| ---- | ---- | ----- |
| `GET /bank/general-ledger` (`ADMIN`; `WebSecurityConfig`: `/bank/**` → `hasRole("ADMIN")`) | `summary(caller)` | Title «Libro mayor». One table: columns currency, in, out, value in EUR, margin earned, operations; one row per `currencies` element; a total row with debits = credits and FX income; below it, customer deposits next to the accounts' balances, marked as matching when `reconciled()` and as «pendiente de conciliar» otherwise. With no entries, an empty-state message instead of the table. Amounts with `WebFormat.money` in the chosen language: `amountIn`/`amountOut` with the row's `currency`; `ledgerValue`, `marginEarned` and every total with `ledgerCurrency`. `cash` and `foreignCurrencyPosition` are not shown (REST only); the total row shows `total.entries()` as its operations. htmx navigation like the other screens |
| header (`fragments/layout.html`) | a model attribute common to every page (set by `WebModelAdvice`, and by `WebExceptionHandler` for the error pages; name up to web-dev, not `admin`) | link «Libro mayor» only for the administrator |

## Changes

- 2026-12-07, round 1 (lead): `operations`/`entries`, `accountBalances`, the REST response record, the formatting of each amount and the header attribute clarified after the reviews; no signature changed.
