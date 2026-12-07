# Plan: Manual journal entries by the administrator

- **Issue:** [#260](https://github.com/dawnrock/Proyect-DDD-Claude/issues/260)
- **Type:** feature
- **Phase:** 2 · Hexagonal architecture
- **Base branch:** `Hexagonal`
- **Date:** 2026-12-07
- **Status:** in progress
- **Total estimate:** ~125 min (14 tasks: T0 + 8 back + 3 web + 2 both)

## Goal

Since #259 the double-entry general ledger books every movement of money, but the administrator, its manager, can only read it: **an error cannot be corrected without touching the database**. The administrator can now **post manual journal entries** (adjustments, with a reason) and **reverse** them with an entry that swaps their debits and credits. Nothing is ever deleted or changed, and the ledger stays reconciled with the accounts: a manual entry never touches *Customer deposits* (R42 holds), and only manual entries can be reversed (the user's decisions, 2026-12-07).

### Out of scope

- Reversing automatic entries (deposits, withdrawals, exchanges): they mirror real movements and are corrected with another movement.
- Manual lines on *Customer deposits*.
- Editing or deleting an entry, drafts, approval by a second person, attachments.
- A web form with more than two lines: the web posts debit + credit; the API accepts any number of lines.
- Revaluation of the foreign-currency position (#261) and closing periods.
- Changing `Monolithic` (frozen).

## Context

| Layer / package | File | Change |
| --------------- | ---- | ------ |
| `domain.model` | `LedgerAccount.java` | New accounts `OPERATING_EXPENSES` (expense) and `BANK_EQUITY` (equity); natures `EXPENSE`, `EQUITY` |
| `domain.model` | `JournalSource.java` | Kinds `MANUAL` (id = the entry's own id) and `REVERSAL` (id = the reversed entry's id, so the unique source forbids a second reversal) |
| `domain.model` | `JournalEntry.java` | Customer account becomes optional (`Optional<UUID> customerAccount()`); `reason` and `postedBy` for manual entries and reversals; `postManual(...)`, `reverse(...)`; shape rules for `MANUAL` and `REVERSAL` (R43, R44) |
| `domain.model` | `InvalidJournalEntryException.java`, `EntryNotReversibleException.java` (new) | Domain exceptions with `Translatable` codes (ADR 0029): 422 |
| `domain.model` | `GeneralLedgerReport.java` | Balances of the new accounts; manual lines on the position count in their currency's row |
| `domain.model` | `JournalEntryRepository.java` | `findById(UUID)` |
| `application` | `GeneralLedgerCommands` (input port), `PostManualEntryCommand`, `ManualLineCommand`, `ReverseEntryCommand`, `ManualEntrySummary`, `ManualLineSummary`, `JournalEntryNotFoundException` (new); `GeneralLedgerQueries` (+ `manualEntries`), `LedgerTotals` (+ `operatingExpenses`, `bankEquity`), `GeneralLedgerService` | Post, reverse and list, administrator only, each in one unit of work; an audit log line per posting |
| `adapter.out.persistence` | `V6__manual_journal_entries.sql`, `JournalEntryEntity`, `JournalEntryMapper`, `JpaJournalEntryRepository` | `account_id` nullable; `reason`, `posted_by`; a check that manual entries and reversals carry both |
| `adapter.in.rest` | `GeneralLedgerController`, requests and responses, `RestExceptionHandler` | `GET`/`POST /api/bank/general-ledger/entries`, `POST /api/bank/general-ledger/entries/{id}/reversal` |
| `adapter.in.web` | `GeneralLedgerWebController` (or new `ManualEntryWebController`), forms, `bank/general-ledger.html` | «Asientos manuales» section: list, two-line form, «Anular» with a reason |
| `i18n` | `messages*.properties` (es, en, ca, eu) | Error codes, account names, screen texts |
| docs | ADR 0034, `glosario.md`, `threat-model.md`, `openapi.yaml` + `CHANGELOG.md`, contract `docs/contracts/manual-journal-entries.md`, `docs/ia/*` | — |

**DDD decisions**

- **Same aggregate.** A manual entry is a `JournalEntry` like the automatic ones, with the same invariants (R38) and its own shape rules. `JournalEntry.postManual(lines, reason, postedBy, now)` creates it; `entry.reverse(reason, postedBy, now)` returns a **new** entry (the original is never changed).
- **Who posted it.** `postedBy` is the administrator's username, a plain `String` in the entry: in accounting, the author of an entry is part of the record. The domain does not know `Caller`; the application passes `caller.username()`.
- **R43 (manual entry):** posted with a reason (not blank, at most 500 characters), at least two lines that balance (R38), **never on `CUSTOMER_DEPOSITS`**; a line on the foreign-currency position must carry its foreign amount (in another currency than EUR), and no other line can. Violations → `InvalidJournalEntryException` with one code per rule (`error.journal-entry.unbalanced`, `.customer-deposits`, `.reason`, `.foreign-amount`, `.lines`), 422.
- **R44 (reversal):** only a `MANUAL` entry can be reversed (`EntryNotReversibleException`, 422), with a reason, by a `REVERSAL` entry with the same lines and swapped sides. Its source is `(REVERSAL, original id)`: the unique source makes a second reversal impossible; the service checks `existsFor` first and answers `error.journal-entry.already-reversed` (422). A reversal cannot itself be reversed.
- **New ledger accounts.** Without a counterpart, adjustments would only move money between cash and FX income. `OPERATING_EXPENSES` (expense, debit-normal) and `BANK_EQUITY` (equity, credit-normal) give the usual ones (a cash difference, a capital contribution). Still an enum (ADR 0033).
- **Audit.** The entry itself is the audit record: who, when, why, and the link to what it reverses; the table is append-only. The service also writes an audit log line (`log.info`, like `AuditLogListener`). Not a security event: ADR 0031 keeps those for attack signals (lockouts, forbidden operations, which already cover a customer trying this).
- **Access (R41).** Administrator only: `/bank/**` and `/api/bank/**` already require `ADMIN`, and every new use case checks `caller.admin()` (`ForbiddenOperationException`, 403).
- **Summary.** `LedgerTotals` gains `operatingExpenses` and `bankEquity` (an additive change to the #259 contract, REST 2.8.0). The reconciliation (R42) is unchanged, because manual entries never touch customer deposits.

**New business rules (glossary)**

| Rule | Text |
| ---- | ---- |
| R43 | A manual journal entry is posted only by the administrator, with a reason, with at least two balanced lines and never on customer deposits; a line on the foreign-currency position carries its foreign amount |
| R44 | Only a manual journal entry can be reversed, once, by a new entry with the same lines on the opposite sides and a reason; no entry is ever deleted or changed |

## Tasks

### [x] T0 — Contract (~10 min)

- **Side:** both
- **Layer:** application · docs
- **Files:** `docs/contracts/manual-journal-entries.md`, `GeneralLedgerCommands`, `PostManualEntryCommand`, `ManualLineCommand`, `ReverseEntryCommand`, `ManualEntrySummary`, `ManualLineSummary` (records without logic), `GeneralLedgerQueries.manualEntries`, `LedgerTotals` (+ two fields), the new error codes in the four bundles, fragment of `docs/api/openapi.yaml`
- **Depends on:** —
- **What to do:**
  1. Write the contract from `implement-plan-team/assets/contract-template.md`:
     - `ManualEntrySummary post(Caller, PostManualEntryCommand(String reason, List<ManualLineCommand(String account, String side, BigDecimal amount, BigDecimal foreignAmount, String foreignCurrency)>))`.
     - `ManualEntrySummary reverse(Caller, ReverseEntryCommand(UUID entryId, String reason))`.
     - `List<ManualEntrySummary> manualEntries(Caller)`, newest first: `ManualEntrySummary(UUID id, String kind, Instant bookedAt, String postedBy, String reason, List<ManualLineSummary> lines, Optional<UUID> reverses, Optional<UUID> reversedBy)`.
  2. Errors:

     | Error | Web | REST |
     | ----- | --- | ---- |
     | not an administrator | 403 page | 403 |
     | invalid input (unknown account or side, amount ≤ 0, blank or too long reason) | message on the form | 400 |
     | R43 broken (unbalanced, customer deposits, foreign amount) | message on the form | 422 |
     | R44 broken (not manual, already reversed) | notice on the page | 422 |
     | unknown entry | 404 page | 404 |

  3. REST: `GET /api/bank/general-ledger/entries` → 200; `POST /api/bank/general-ledger/entries` → 201 + `Location`; `POST /api/bank/general-ledger/entries/{id}/reversal` with `{reason}` → 201. Screens: «Asientos manuales» on `/bank/general-ledger` (list with «Anular», and a form: debit account, credit account, amount, optional foreign amount and currency, reason).
  4. backend-dev and web-dev review and agree on it.
- **Acceptance criteria:**
  - [x] Contract agreed and frozen in a commit; `./mvnw verify` compiles against the new types.

### [ ] T1 — New ledger accounts (~5 min)

- **Side:** back
- **Layer:** domain
- **Files:** `LedgerAccount.java`, `JournalEntryTests.java`
- **Depends on:** T0
- **What to do:**
  1. `OPERATING_EXPENSES(EXPENSE)` and `BANK_EQUITY(EQUITY)`; `isDebitNormal()` true for assets and expenses.
- **Acceptance criteria:**
  - [ ] Test: each account has its nature and its normal side.

### [ ] T2 — Manual entries in the aggregate (~10 min)

- **Side:** back
- **Layer:** domain
- **Files:** `JournalSource.java`, `JournalEntry.java`, `InvalidJournalEntryException.java`, `JournalEntryTests.java`
- **Depends on:** T1
- **What to do:**
  1. Kinds `MANUAL` and `REVERSAL`; `customerAccount()` optional (present for the automatic kinds, empty for the manual ones); `reason()` and `postedBy()` (present only for `MANUAL` and `REVERSAL`).
  2. `JournalEntry.postManual(lines, reason, postedBy, now)` with the R43 checks and their codes; `reconstitute` checks them too.
- **Acceptance criteria:**
  - [ ] Tests: a balanced manual entry with a reason is posted; unbalanced, on customer deposits, without a reason, a position line without foreign amount, and a foreign amount on another account are rejected, each with its code.

### [ ] T3 — Reversal (~10 min)

- **Side:** back
- **Layer:** domain
- **Files:** `JournalEntry.java`, `EntryNotReversibleException.java`, `JournalEntryTests.java`
- **Depends on:** T2
- **What to do:**
  1. `entry.reverse(reason, postedBy, now)`: only for `MANUAL` (`EntryNotReversibleException`); a new `REVERSAL` entry with source `(REVERSAL, entry.id())` and the same lines on the opposite sides; the original is unchanged.
- **Acceptance criteria:**
  - [ ] Tests: the reversal swaps every side and balances; reversing an automatic entry or a reversal is rejected; a reversal needs a reason.

### [ ] T4 — Report with the new accounts (~5 min)

- **Side:** back
- **Layer:** domain
- **Files:** `GeneralLedgerReport.java`, `GeneralLedgerReportTests.java`
- **Depends on:** T2
- **What to do:**
  1. Balances of `OPERATING_EXPENSES` and `BANK_EQUITY`; a manual line on the position counts in its currency's row (debit in, credit out); a manual entry and its reversal cancel out.
- **Acceptance criteria:**
  - [ ] Tests: a 10 € cash difference (expenses against cash) and its reversal leave every balance as before; debits = credits.

### [ ] T5 — Persistence (~10 min)

- **Side:** back
- **Layer:** adapter.out (persistence)
- **Files:** `V6__manual_journal_entries.sql`, `JournalEntryEntity`, `JournalEntryMapper`, `JpaJournalEntryRepository`, `JournalEntryRepository` (+ `findById`), its contract test
- **Depends on:** T3
- **What to do:**
  1. `account_id` nullable; `reason varchar(500)` and `posted_by varchar(100)`, both present exactly for `MANUAL` and `REVERSAL` (check constraint).
  2. `findById` in the port, the in-memory adapter and the JPA one.
- **Acceptance criteria:**
  - [ ] Tests: a manual entry and its reversal are saved and reloaded with reason and author; a second reversal of the same entry is rejected by the unique index.

### [ ] T6 — Use cases (~10 min)

- **Side:** back
- **Layer:** application · config
- **Files:** `GeneralLedgerService.java`, `JournalEntryNotFoundException.java`, `GeneralLedgerServiceTests.java`, `GeneralLedgerConfiguration.java`
- **Depends on:** T4, T5
- **What to do:**
  1. `post`, `reverse` (404 for an unknown entry; `error.journal-entry.already-reversed` if `existsFor(REVERSAL, id)`), `manualEntries` (with `reverses`/`reversedBy`), each in one unit of work, administrator only; the summary with the two new totals; an audit log line per posting.
- **Acceptance criteria:**
  - [ ] Tests: the administrator posts and reverses; a second reversal, an unknown entry and a customer are rejected; the list is newest first with the links between entry and reversal; the summary stays reconciled.

### [ ] T7 — REST endpoints (~10 min)

- **Side:** back
- **Layer:** adapter.in (rest)
- **Files:** `GeneralLedgerController.java`, `ManualEntryRequest`, `ReversalRequest`, `ManualEntryResponse`, `RestExceptionHandler` (if a code needs it), `GeneralLedgerControllerTests.java`
- **Depends on:** T6
- **What to do:**
  1. The three endpoints of the contract, with Bean Validation on the requests and `Location` on the 201s.
- **Acceptance criteria:**
  - [ ] Tests: 201 for a post and a reversal; 400 for invalid input; 422 for R43/R44; 404 for an unknown entry; 403 for a customer.

### [ ] T8 — OpenAPI and changelog (~5 min)

- **Side:** back
- **Layer:** docs
- **Files:** `docs/api/openapi.yaml`, `docs/api/CHANGELOG.md`
- **Depends on:** T7
- **What to do:**
  1. Paths, schemas with examples and the new error codes; `LedgerTotals` with the two new fields; `info.version` 2.7.0 → **2.8.0** (only additions, ADR 0014); changelog entry.
- **Acceptance criteria:**
  - [ ] `npx @redocly/cli lint docs/api/openapi.yaml` without errors; `oasdiff breaking` finds nothing; `node scripts/check-contract-version.mjs` passes.

### [x] T9 — Web: post a manual entry (~10 min)

- **Side:** web
- **Layer:** adapter.in (web)
- **Files:** `ManualEntryWebController.java`, `ManualEntryForm.java`, `ManualEntryWebControllerTests.java`
- **Depends on:** T0
- **What to do:**
  1. `POST /bank/general-ledger/entries` (debit account, credit account, amount, optional foreign amount and currency, reason) against a stub of `GeneralLedgerCommands`; back to the ledger with a notice, or the form with the translated error.
- **Acceptance criteria:**
  - [x] Tests: the administrator posts and sees the notice; an invalid form and an R43 error come back with their message; a customer gets the 403 page.

### [ ] T10 — Web: reverse (~5 min)

- **Side:** web
- **Layer:** adapter.in (web)
- **Files:** `ManualEntryWebController.java`, `ReversalForm.java`, `ManualEntryWebControllerTests.java`
- **Depends on:** T9
- **What to do:**
  1. `POST /bank/general-ledger/entries/{id}/reversal` with a reason; notice on success, translated notice for R44, the 404 page for an unknown entry.
- **Acceptance criteria:**
  - [ ] Tests: success, already reversed, unknown entry.

### [ ] T11 — Web: «Asientos manuales» section and texts (~10 min)

- **Side:** web
- **Layer:** adapter.in (web)
- **Files:** `templates/bank/general-ledger.html`, `GeneralLedgerWebController` (model: `manualEntries`), `messages*.properties` (es, en, ca, eu)
- **Depends on:** T10
- **What to do:**
  1. The list (date, author, reason, lines, «Anulado» / «Anula a …», «Anular» with a reason only on a manual entry not yet reversed), the form, and the two new totals in the summary. Texts first in Spanish, then translated (ADR 0029).
- **Acceptance criteria:**
  - [ ] Tests: the page shows the list, the form and the two new totals; a reversed entry has no «Anular»; `TemplatesTextTests` and `TemplatesCspTests` green.

### [ ] T12 — Integration of both sides (~10 min)

- **Side:** both
- **Layer:** tests
- **Files:** `ManualJournalEntriesEndToEndTests.java`
- **Depends on:** T8, T11
- **What to do:**
  1. With the real service and the database: the administrator posts a cash difference on the web and reverses it through REST; the summary shows the expense and then cancels it, and stays reconciled (R42); a second reversal is 422; a customer gets 403 on both sides.
- **Acceptance criteria:**
  - [ ] Test green; `./mvnw verify` green.

### [ ] T13 — Documentation (~10 min)

- **Side:** both
- **Layer:** docs
- **Files:** `docs/adr/0034-manual-journal-entries.md` (+ README), `docs/dominio/glosario.md`, `docs/arquitectura/threat-model.md`, `docs/arquitectura/fase-2-hexagonal.md`, `docs/ia/*`
- **Depends on:** T12
- **What to do:**
  1. ADR 0034: manual entries in the same aggregate, append-only with reversal, never on customer deposits, the two new accounts, audit in the entry; alternatives (editing entries, reversing automatic entries, security events).
  2. Glossary: R43, R44 with their tests; manual entry, reversal, reason, operating expenses, bank equity. Threat model: the administrator's power over the books (T/R: append-only, author and reason, reconciliation untouched). Phase 2 design, project status, `decisiones.md`, `pendientes.md`, `historial.md`.
- **Acceptance criteria:**
  - [ ] Every rule in the glossary names a test that exists.

## Global acceptance criteria

**Specific:**

- [ ] The administrator posts a balanced manual entry with a reason and reverses it, on the web and through the REST API; nothing is deleted or changed.
- [ ] A manual entry never touches customer deposits, so the ledger stays reconciled with the accounts (R42).
- [ ] An automatic entry, a reversal or an entry already reversed cannot be reversed.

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

- **`customerAccount()` becomes optional.** `JournalEntry.accountId()` is used by the report, the mapper and the #259 tests; the rename touches them (back side only).
- **Schemathesis and the new POSTs.** The contract tests will post random manual entries as the administrator; they are append-only and valid ones are harmless, but they fill the local database during the run (as with other POSTs).
- **No second pair of eyes.** One administrator posts and reverses alone; a four-eyes approval is out of scope (it would need a second administrator and a pending state).
- **Audit only in the entry and the log.** If a security event per posting is wanted later (ADR 0031), it is a small addition in the input adapters.
