# Contract: manual journal entries

- **Issue:** [#260](https://github.com/dawnrock/Proyect-DDD-Claude/issues/260) · **Plan:** in [#260](https://github.com/dawnrock/Proyect-DDD-Claude/issues/260)
- **Status:** frozen at `6f70c1a`
- **Agreed by:** backend-dev, web-dev (rounds: 1; both agreed, backend-dev with three clarifications and web-dev with two, none in conflict; the teammates could not message each other, so the lead merged both reviews)

Builds on the frozen contract of #259 (`general-ledger.md`): `GeneralLedgerQueries.summary`, `GeneralLedgerSummary`, the `/bank/**` and `/api/bank/**` security (`ADMIN`), the web 403 page, `ErrorMessages` and the `ProblemDetail` with `code` are reused as they are. How entries are built, stored and checked (the aggregate, R43, R44, V6) is internal to the back side.

## Application service

Phase 2: a new input port `GeneralLedgerCommands` and one more query in `GeneralLedgerQueries`, both implemented by `GeneralLedgerService` (built by `config.GeneralLedgerConfiguration`; no Spring annotations). In this commit the three new methods throw `UnsupportedOperationException`; backend-dev implements them in T6.

```java
public interface GeneralLedgerCommands {
    // Admin only (R41). Posts a manual entry (R43) in one unit of work and writes an audit log line.
    // Throws ForbiddenOperationException.postJournalEntries(), InvalidJournalEntryException.
    ManualEntrySummary post(Caller caller, PostManualEntryCommand command);

    // Admin only. Posts the reversal of a manual entry (R44): same lines, opposite sides, with a reason.
    // Throws ForbiddenOperationException.postJournalEntries(), JournalEntryNotFoundException,
    // EntryNotReversibleException (not manual, already reversed), InvalidJournalEntryException (reason).
    ManualEntrySummary reverse(Caller caller, ReverseEntryCommand command);
}

public interface GeneralLedgerQueries {
    GeneralLedgerSummary summary(Caller caller);                 // #259, unchanged
    // Admin only: manual entries and reversals, newest first (by bookedAt, then id). Automatic entries are not listed.
    // Throws ForbiddenOperationException.viewGeneralLedger().
    List<ManualEntrySummary> manualEntries(Caller caller);
}
```

## Commands (input)

Each command checks its format when built, like the other commands (`CommandValidation`, `InvalidValueException`, 400 in REST, the message on the web form). In this commit the records only check for nulls; backend-dev adds the format checks in T6 with these codes.

| Command (`record`) | Field | Type | Required | Rules (code if broken) |
| ------------------ | ----- | ---- | -------- | ---------------------- |
| `PostManualEntryCommand` | `reason` | `String` | yes | not blank, at most `MAX_REASON_LENGTH` = 500 characters (`validation.journal-entry.reason`) |
| | `lines` | `List<ManualLineCommand>` | yes | at most `MAX_LINES` = 20 (`validation.journal-entry.lines-max`). Fewer than two lines is R38 in the domain (`error.journal-entry.lines`, 422) |
| | factory `of(reason, debit, credit)` | — | — | the web's two-line entry |
| `ManualLineCommand` | `account` | `String` | yes | one of `ACCOUNTS` = `CASH`, `FOREIGN_CURRENCY_POSITION`, `FX_INCOME`, `OPERATING_EXPENSES`, `BANK_EQUITY` (`validation.journal-entry.account`); `CUSTOMER_DEPOSITS` is rejected here too, as it is not in `ACCOUNTS` |
| | `side` | `String` | yes | one of `SIDES` = `DEBIT`, `CREDIT` (`validation.journal-entry.side`) |
| | `amount` | `BigDecimal` | yes | in EUR, positive after rounding to 2 decimals, at most 999 999 999.99 (`validation.amount.positive`, `validation.amount.max`) |
| | `foreignAmount` | `Optional<BigDecimal>` | no | if present, positive after rounding to the digits of `foreignCurrency` (HALF_UP, like `requireValidAmount`) and at most 999 999 999.99 (`validation.journal-entry.foreign-amount`). In EUR, on a line that is not the position, or missing on a position line: R43 in the domain (`error.journal-entry.foreign-amount`, 422) |
| | `foreignCurrency` | `Optional<String>` | no | if present, a valid ISO 4217 code (`error.currency.invalid`). Present without `foreignAmount`, or the other way round: `validation.journal-entry.foreign-amount` |
| | factory `of(account, side, amount)` | — | — | a line without foreign amount |
| `ReverseEntryCommand` | `entryId` | `UUID` | yes | — |
| | `reason` | `String` | yes | as in `PostManualEntryCommand` |

Rules that depend on the whole entry stay in the domain and are 422 (`InvalidJournalEntryException`): unbalanced, fewer than two lines, a foreign amount on a line that is not the position (or the position without one, or in EUR). The domain also rejects customer deposits and a bad reason (`error.journal-entry.customer-deposits`, `.reason`) as a defence in depth, but a command never lets them through.

## Views (output)

| View (`record`) | Field | Type | Notes |
| --------------- | ----- | ---- | ----- |
| `ManualEntrySummary` | `id` | `UUID` | |
| | `kind` | `String` | `MANUAL` or `REVERSAL` |
| | `bookedAt` | `Instant` | |
| | `postedBy` | `String` | the administrator's username (`caller.username()`) |
| | `reason` | `String` | |
| | `lines` | `List<ManualLineSummary>` | in the order posted; a reversal has the original's lines in the same order with the sides swapped |
| | `reverses` | `Optional<UUID>` | in a `REVERSAL`, the manual entry it reverses; empty in a `MANUAL` |
| | `reversedBy` | `Optional<UUID>` | in a reversed `MANUAL`, its reversal; empty otherwise |
| | `reversible()` | `boolean` (method) | `MANUAL` and not reversed: the web shows «Anular» only then |
| `ManualLineSummary` | `account` | `String` | one of `ManualLineCommand.ACCOUNTS` |
| | `side` | `String` | `DEBIT` or `CREDIT` |
| | `amount` | `BigDecimal` | EUR, 2 decimals |
| | `foreignAmount`, `foreignCurrency` | `Optional<BigDecimal>`, `Optional<String>` | only on a `FOREIGN_CURRENCY_POSITION` line |
| `LedgerTotals` (#259, two new components before `entries`) | `operatingExpenses` | `BigDecimal` | balance of operating expenses (debit-normal) |
| | `bankEquity` | `BigDecimal` | balance of the bank's equity (credit-normal) |

`reconciled()` is unchanged (R42): manual entries never touch customer deposits. A manual line on the foreign-currency position counts in its currency's row of `currencies` (debit in `amountIn`, credit in `amountOut`; `ledgerValue` moves by its EUR amount) and every manual entry and reversal adds 1 to `operations` in exactly one row: the row of the currency of its **first** position line (in line order) if it has any, otherwise the ledger-currency row, so `total.entries` stays the sum of `operations`. Each position line counts in the row of its own currency, so an entry with position lines in two currencies moves both rows' amounts.

## Errors

| Exception | When | Web (what the user sees) | REST (status + `ProblemDetail.code`) |
| --------- | ---- | ------------------------ | ------------------------------------ |
| `ForbiddenOperationException.postJournalEntries()` (`error.forbidden.journal-entries`) | `post`/`reverse` by a customer (defence in depth: security already filters the paths) | the 403 page | 403 |
| `ForbiddenOperationException.viewGeneralLedger()` | `manualEntries` by a customer | the 403 page | 403 |
| `InvalidValueException` (`validation.journal-entry.*`, `validation.amount.*`, `error.currency.invalid`) | a command's format | back to the page with the form and the message | 400 (`ValidationProblemDetail` if Bean Validation catches it first) |
| `InvalidJournalEntryException` (`error.journal-entry.unbalanced`, `.lines`, `.customer-deposits`, `.reason`, `.foreign-amount`) | R38/R43 | back to the page with the form and the message | 422 |
| `EntryNotReversibleException.notManual(id)` (`error.journal-entry.not-manual`), `.alreadyReversed(id)` (`error.journal-entry.already-reversed`) | R44 | the ledger page with the message as an error notice | 422 |
| `JournalEntryNotFoundException` (`error.journal-entry.not-found`) | unknown id in `reverse` | the 404 page | 404 |

`InvalidJournalEntryException` and `EntryNotReversibleException` are in `domain.model` (they extend `DomainException`, so the existing handlers already give 422); `JournalEntryNotFoundException` in `application` (`NotFoundException`, 404). The messages of every code are in the four bundles (es, en, ca, eu) with this commit.

## REST (fragment of `docs/api/openapi.yaml`)

| Method and path | Request | Response |
| --------------- | ------- | -------- |
| `GET /api/bank/general-ledger/entries` | — | 200 + `ManualJournalEntry[]` · 401 · 403 |
| `POST /api/bank/general-ledger/entries` | `ManualJournalEntryRequest` (`reason`, `lines[]` of `account`, `side`, `amount`, optional `foreignAmount`, `foreignCurrency`) | 201 + `ManualJournalEntry` · 400 · 401 · 403 · 415 · 422 |
| `POST /api/bank/general-ledger/entries/{entryId}/reversal` | `ReversalRequest` (`reason`) | 201 + `ManualJournalEntry` · 400 · 401 · 403 · 404 · 415 · 422 |
| `GET /api/bank/general-ledger` (#259) | — | `LedgerTotals` gains `operatingExpenses` and `bankEquity` |

The 201s have **no `Location` header**: there is no operation to read a single entry (as with currency quotes); the plan said `Location`, the lead dropped it rather than point to a URL that answers 404. `reverses` and `reversedBy` are omitted when empty, like the other optional fields of the API. The paths and schemas are in `openapi.yaml` with this commit; the `info.version` bump (2.8.0) and the changelog come with T8.

## Screens (web)

| Path | Uses | Shows |
| ---- | ---- | ----- |
| `GET /bank/general-ledger` (#259) | `summary(caller)`, `manualEntries(caller)` | Below the totals, a section «Asientos manuales»: the form and the list. The totals row also shows operating expenses and bank equity |
| form (same page) | — | debit account and credit account (the form rejects the same account on both sides with its own message, a web-only check: the domain does not forbid it, it is harmless with N lines in REST) (two selects with `ManualLineCommand.ACCOUNTS`, translated names), amount in EUR, optional foreign amount and currency (they go on the line of the position, whichever side it is on; web-dev decides how to tell the user), reason (textarea, `maxlength` 500) |
| `POST /bank/general-ledger/entries` | `post(caller, PostManualEntryCommand.of(reason, debit, credit))` | success: redirect to `/bank/general-ledger` with a notice; 400/422 errors: the page again with the form filled and the message |
| list (same page) | `manualEntries` | date, author, reason, lines (account, debit or credit, amount, foreign amount), «Anulado» when `reversedBy` is present, «Anula a …» on a reversal, and «Anular» with a reason field only when `reversible()`. Empty-state message when there are none |
| `POST /bank/general-ledger/entries/{id}/reversal` | `reverse(caller, new ReverseEntryCommand(id, reason))` | success: redirect with a notice; R44, or a blank or too long reason (`InvalidValueException` when the command is built): the page with the message as an error notice; unknown id: the 404 page |

Account names, screen texts and notices are web-dev's (T11), first in Spanish and then in en, ca and eu (ADR 0029).

## Changes

<!-- Each renegotiation: date, who asked, what changed and why. -->

- 2026-12-07, round 1 (lead, from the reviews): `minItems: 2` dropped from `ManualJournalEntryRequest.lines` so that fewer than two lines stays the domain's 422 (backend-dev); how an entry with several position lines counts in `operations` fixed (backend-dev); the foreign amount is positive after rounding to its currency's digits (backend-dev); the same account on both sides is rejected by the web form only, and a bad reversal reason is an error notice (web-dev). No signature changed.
