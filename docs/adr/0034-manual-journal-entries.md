# 0034 · Manual journal entries, append-only with reversal

- **Status:** accepted · 2026-12-07
- **Issue:** #260 · **Contract:** `docs/contracts/manual-journal-entries.md` · **Related:** [ADR 0033](0033-general-ledger.md), [0030](0030-threat-model.md), [0031](0031-security-events.md)

## Context

Since #259 the double-entry general ledger books every movement of money from the domain events, but its manager, the administrator, can only read it: a cash difference, a capital contribution or a correction could only be made by touching the database. The user decided (2026-12-07) that:

- manual entries can use **every ledger account except customer deposits**, with two new ones for the usual adjustments;
- **only manual entries can be reversed**; automatic entries mirror real movements and are corrected with another movement;
- the web posts a two-line entry (debit and credit); the REST API accepts any number of lines.

## Decision

- **Same aggregate.** A manual entry is a `JournalEntry` like the automatic ones, with the same invariants (R38) and its own shape rules (R43). `JournalEntry.postManual(lines, reason, postedBy, now)` creates it; `entry.reverse(reason, postedBy, now)` returns a **new** `REVERSAL` entry with the same lines on the opposite sides (R44). The original is never changed.
- **Append-only.** No entry is edited or deleted. A mistake is corrected by reversing the entry and posting the right one.
- **Never on customer deposits (R43).** Customer deposits move only with the checking accounts, so the reconciliation (R42) holds whatever the administrator posts. The application rejects the account as invalid input (400) and the domain as a rule (422), as a defence in depth.
- **Two new ledger accounts.** `OPERATING_EXPENSES` (expense, debit-normal) and `BANK_EQUITY` (equity, credit-normal); without them adjustments could only move money between cash and FX income. Still an enum (ADR 0033).
- **Who and why are part of the entry.** `postedBy` (the administrator's username; the domain does not know `Caller`) and `reason` (at most 500 characters) are stored with every manual entry and reversal; the customer account becomes optional (`customerAccount()`), empty for them. Flyway V6 makes `account_id` nullable and a check constraint requires reason and author exactly on `MANUAL` and `REVERSAL` entries.
- **One reversal at most.** The reversal's source is `(REVERSAL, original id)`, so the unique source of #259 forbids a second one; the service checks `existsFor` first, and a race on the unique index is translated into the same `already-reversed` error (422), not a 500.
- **Audit.** The entry itself is the audit record (who, when, why, and what it reverses), and the service writes one audit log line per posting (without the free-text reason). It is not a security event: ADR 0031 keeps those for attack signals, and a customer trying this is already one (forbidden operation).
- **Administrator only (R41).** `/bank/**` and `/api/bank/**` already require `ADMIN`; `post`, `reverse` and `manualEntries` check `caller.admin()` again.

## Consequences

- The administrator corrects the books from the application, with a trail of who did what and why, and the ledger stays reconciled with the accounts.
- One administrator posts and reverses alone: there is no second pair of eyes.
- The REST contract grows to 2.8.0 (three operations and two new totals, only additions).

## Alternatives considered

- **Editing or deleting entries:** simpler for the user, but it destroys the trail that makes books trustworthy; accounting corrects by reversal.
- **Reversing automatic entries too:** the ledger would no longer mirror the movements, and a reversed deposit would break the reconciliation (R42).
- **A separate aggregate for manual entries:** duplicates the invariants of `JournalEntry` and splits the report in two.
- **A security event per posting:** useful for alerts on a busy books team; today the entry and the log line are enough, and it would be a small addition in the input adapters.
- **Approval by a second administrator (four eyes):** needs a pending state and a second administrator; left out of scope.
