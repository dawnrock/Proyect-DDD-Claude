# Plan: Revalue the foreign-currency position at the day's rate

- **Issue:** [#261](https://github.com/dawnrock/Proyect-DDD-Claude/issues/261)
- **Type:** feature
- **Phase:** 2 · Hexagonal architecture
- **Base branch:** `Hexagonal`
- **Date:** 2026-12-07
- **Status:** in progress
- **Total estimate:** ~120 min (13 tasks: T0 + 8 back + 2 web + 2 both)

## Goal

Since #259 the general ledger keeps the bank's **position in each foreign currency** (the pounds, dollars and francs customers paid in), valued in euros **at the market rate of the day of each exchange**. Rates move every day, so that value drifts from reality: the bank has an **unrealized FX gain or loss** that appears nowhere. The ledger now **revalues the position at the day's rate** and books the difference as an unrealized FX gain or loss:

- every day at 17:00 Madrid time, after the ECB publishes;
- and whenever the administrator asks, on the web and through the REST API.

### Out of scope

- Reversing a revaluation, or revaluing at a rate the administrator types in.
- Realized FX results (selling the position) and closing periods.
- Asking the provider for the rate when the ledger screen is opened: the screen shows the last revaluation (the user's decision, 2026-12-07).
- Posting manual entries on the two new accounts: only revaluations move them.
- Changing `Monolithic` (frozen).

## Context

| Layer / package | File | Change |
| --------------- | ---- | ------ |
| `domain.model` | `LedgerAccount.java` | `UNREALIZED_FX_GAINS` (income) and `UNREALIZED_FX_LOSSES` (expense) |
| `domain.model` | `JournalSource.java`, `Revaluation.java` (new), `JournalEntry.java`, `AutomaticEntryRules.java` | Kind `REVALUATION`; value object `Revaluation(currency, rate, rateDate)`; `JournalEntry.forRevaluation(...)` with its shape (R45) |
| `domain.model` | `GeneralLedgerReport.java` | A revaluation moves its currency row's `ledgerValue`; each row keeps the accumulated revaluation and the last rate and date; the position's foreign balance per currency |
| `adapter.out.persistence` | `V7__fx_revaluation.sql`, `JournalEntryEntity`, `JournalEntryMapper`, `JpaJournalEntryRepository` | `revalued_currency`, `revaluation_rate`, `rate_date` on `journal_entry`, present exactly on `REVALUATION`; a race on the unique source is "already revalued" |
| `application` | `RevaluationCommands`, `RevaluationService`, `RevaluationResult`, `CurrencyRevaluation` (new), `CurrencyLedgerTotals` (+3), `LedgerTotals` (+2), `GeneralLedgerService` (summary fields) | The use case: rates first, outside any unit of work; one entry per currency, each in its own unit of work; administrator only |
| `adapter.in.scheduler` | `GeneralLedgerRevaluationScheduler.java` (new) | Daily at 17:00 `Europe/Madrid` (`app.general-ledger.revaluation-cron`, `-zone`) |
| `adapter.in.rest` | `GeneralLedgerController`, `RevaluationResponse`, `GeneralLedgerResponse` | `POST /api/bank/general-ledger/revaluations`; the summary's new fields |
| `adapter.in.web` | `RevaluationWebController` (new), `bank/general-ledger.html`, `messages*.properties` | «Revalorizar ahora» button and its notices; columns and totals |
| docs | ADR 0035, `glosario.md`, `threat-model.md`, `openapi.yaml` + `CHANGELOG.md`, `schemathesis.toml`, contract `docs/contracts/fx-position-revaluation.md`, `docs/ia/*` | — |

**DDD decisions**

- **One entry per currency and rate date.** `JournalEntry.forRevaluation(revaluation, foreignBalance, bookedValue, bookedAt)`:
  - the target value is `revaluation.rate().convert(foreignBalance)`, rounded HALF_UP to cents (R12);
  - the difference is target − booked value;
  - zero → no entry (`Optional.empty()`).
  - A gain debits `FOREIGN_CURRENCY_POSITION` and credits `UNREALIZED_FX_GAINS`; a loss debits `UNREALIZED_FX_LOSSES` and credits the position (R45).
- **The source makes it idempotent.** Its source is `(REVALUATION, UUID.nameUUIDFromBytes("REVALUATION:GBP:2026-12-07"))`: deterministic from the currency and the **rate's** date. A second pass with the same rate (a weekend, a holiday, the scheduler and the button on the same day) finds the source booked and books nothing (R46). A race between two passes ends on the unique index, translated as "already revalued", like a second reversal (#260).
- **What the entry stores.**
  - The `Revaluation` (currency, rate, rate date) is stored with the entry, so the report can show the last rate and date without calling the provider.
  - The position line carries **no foreign amount**: a revaluation changes the euro value, not the pounds held. `AutomaticEntryRules` gets the shape of the `REVALUATION` kind: no customer account, reason or author, the two lines above, and the line currency matching the `Revaluation`.
- **Who revalues.** The position's foreign balance and booked value come from `GeneralLedgerReport` (row: `amountIn − amountOut` and `ledgerValue`). So a revaluation always brings the booked value to the day's rate, whatever earlier revaluations, exchanges or manual entries did.
- **Provider first, nothing half-booked.** The service:
  1. asks every rate first, outside any unit of work (ADR 0032: the global lock is not held while the provider answers);
  2. if any rate is unavailable, books nothing and throws `ExchangeRateUnavailableException`. That is a 503 in REST, an error notice on the web, and a warning in the scheduler log, retried at the next pass.
  3. otherwise books one entry per currency, each in its own unit of work.

  A pair the provider does not publish is reported as `NO_RATE` and skipped.
- **Result of a pass.** `RevaluationResult(List<CurrencyRevaluation>)`. Each `CurrencyRevaluation` has the currency, the rate and its date, the difference, and a status: `BOOKED`, `UNCHANGED` (difference zero), `ALREADY_REVALUED` (same rate date) or `NO_RATE`.
- **Access (R41).** `revalue(Caller)` is administrator only; the scheduler calls it as `Caller.system()`. An audit log line per pass, no security event (as #260).
- **Reconciliation untouched.** Revaluations never touch customer deposits (R42 holds).

**New business rules (glossary)**

| Rule | Text |
| ---- | ---- |
| R45 | Revaluing a currency books the difference between its foreign balance at the day's rate (rounded to cents) and its booked value: a gain debits the position and credits unrealized FX gains; a loss debits unrealized FX losses and credits the position; no difference, no entry |
| R46 | A currency is revalued at most once per rate date; if the provider cannot give every rate, nothing is booked |

## Tasks

### [x] T0 — Contract (~10 min)

- **Side:** both
- **Layer:** application · docs
- **Files:** `docs/contracts/fx-position-revaluation.md`, `RevaluationCommands.revalue` and the stub `RevaluationService` (its own port: `GeneralLedgerService` is at PMD's coupling limit), `RevaluationResult`, `CurrencyRevaluation`, `CurrencyLedgerTotals` (+ `revaluation`, `lastRevaluationRate`, `lastRevaluationDate`), `LedgerTotals` (+ `unrealizedFxGains`, `unrealizedFxLosses`), error and notice codes in the four bundles, fragment of `docs/api/openapi.yaml`
- **Depends on:** —
- **What to do:**
  1. `RevaluationResult revalue(Caller caller)`.
     - `RevaluationResult(List<CurrencyRevaluation> currencies)`.
     - `CurrencyRevaluation(String currency, Optional<BigDecimal> rate, Optional<LocalDate> rateDate, BigDecimal difference, String status)`; `difference` is signed: positive is a gain.
  2. Errors: a customer gets 403 (`error.forbidden.revaluation`); the provider unavailable gets 503 in REST and an error notice on the web.
  3. REST: `POST /api/bank/general-ledger/revaluations` (no body) → 200 + `RevaluationResult`. Screen: «Revalorizar ahora» on `/bank/general-ledger` (`POST /bank/general-ledger/revaluations`), new columns «Revalorización» and «Último tipo», two new totals.
  4. backend-dev and web-dev review and agree on it.
- **Acceptance criteria:**
  - [x] Contract agreed and frozen in a commit; `./mvnw verify` compiles against the new types.

### [ ] T1 — New ledger accounts (~5 min)

- **Side:** back
- **Layer:** domain
- **Files:** `LedgerAccount.java`, `JournalEntryTests.java`
- **Depends on:** T0
- **What to do:**
  1. `UNREALIZED_FX_GAINS(INCOME)` and `UNREALIZED_FX_LOSSES(EXPENSE)`; they are not in `ManualLineCommand.ACCOUNTS`.
- **Acceptance criteria:**
  - [ ] Test: each account has its nature and normal side; neither is offered for manual entries.

### [ ] T2 — The revaluation entry (~10 min)

- **Side:** back
- **Layer:** domain
- **Files:** `JournalSource.java`, `Revaluation.java`, `JournalEntry.java`, `AutomaticEntryRules.java`, `RevaluationTests.java`, `JournalEntryTests.java`
- **Depends on:** T1
- **What to do:**
  1. Kind `REVALUATION`.
  2. `Revaluation(Currency currency, BigDecimal rate, LocalDate rateDate)`, positive rate, not EUR, with `source()`: the deterministic id.
  3. `JournalEntry.forRevaluation(...)` returns `Optional<JournalEntry>` (R45); its shape is checked again on `reconstitute`.
- **Acceptance criteria:**
  - [ ] Tests:
    - 100 GBP booked at 117.00 € and revalued at 1.19 → +2.00 € gain;
    - revalued at 1.15 → 2.00 € loss;
    - at 1.17 → no entry;
    - the same currency and date give the same source.

### [ ] T3 — The report with revaluations (~10 min)

- **Side:** back
- **Layer:** domain
- **Files:** `GeneralLedgerReport.java`, `GeneralLedgerReportTests.java`
- **Depends on:** T2
- **What to do:**
  1. A revaluation moves its row's `ledgerValue` (not `amountIn`/`amountOut`) and adds to the row's accumulated revaluation.
  2. The row keeps the last revaluation's rate and date, and counts the revaluation in `operations`.
  3. The balances of the two new accounts.
- **Acceptance criteria:**
  - [ ] Tests: an exchange plus a gain revaluation plus a loss revaluation leave the right `ledgerValue`, accumulated revaluation, last rate and both balances; debits = credits; `operations` still sums to `entries`.

### [ ] T4 — Persistence (~10 min)

- **Side:** back
- **Layer:** adapter.out (persistence)
- **Files:** `V7__fx_revaluation.sql`, `JournalEntryEntity`, `JournalEntryMapper`, `JpaJournalEntryRepository`, `JpaJournalEntryRepositoryTests`
- **Depends on:** T2
- **What to do:**
  1. `revalued_currency char(3)`, `revaluation_rate numeric(24,12)`, `rate_date date`, all three present exactly on `REVALUATION` (check constraint).
  2. The unique-source race on a `REVALUATION` is "already revalued", like a second reversal.
- **Acceptance criteria:**
  - [ ] Tests: a revaluation is saved and reloaded with its rate and date; the check rejects a revaluation without them; a second save of the same source is reported as already revalued.

### [ ] T5 — Use case (~10 min)

- **Side:** back
- **Layer:** application · config
- **Files:** `RevaluationService.java`, `GeneralLedgerConfiguration.java`, `RevaluationServiceTests.java`
- **Depends on:** T3, T4
- **What to do:**
  1. `revalue(Caller)`:
     - administrator only;
     - every foreign row with a non-zero balance or booked value;
     - rates first; any `ExchangeRateUnavailableException` → nothing booked;
     - then one entry per currency, each in its unit of work, skipped when its source exists;
     - one audit log line.
  2. `summary` fills the new fields.
- **Acceptance criteria:**
  - [ ] Tests:
    - booked, unchanged, already revalued and no-rate statuses;
    - a provider failure on the second currency books nothing;
    - a customer is rejected;
    - the summary shows the accumulated revaluation and stays reconciled.

### [ ] T6 — Daily scheduler (~5 min)

- **Side:** back
- **Layer:** adapter.in (scheduler)
- **Files:** `GeneralLedgerRevaluationScheduler.java`, `application.properties`, its test
- **Depends on:** T5
- **What to do:**
  1. `@Scheduled(cron = "${app.general-ledger.revaluation-cron:0 0 17 * * *}", zone = "${app.general-ledger.revaluation-zone:Europe/Madrid}")`.
  2. It calls `revalue(Caller.system())` and logs the result; it catches `ExchangeRateUnavailableException` with a warning (retried at the next pass).
- **Acceptance criteria:**
  - [ ] Tests: a pass logs the result; an unavailable provider does not throw out of the scheduler.

### [ ] T7 — REST endpoint (~10 min)

- **Side:** back
- **Layer:** adapter.in (rest)
- **Files:** `GeneralLedgerController.java`, `RevaluationResponse`, `GeneralLedgerResponse`, `GeneralLedgerControllerTests.java`
- **Depends on:** T5
- **What to do:**
  1. `POST /api/bank/general-ledger/revaluations` → 200; the summary's new fields (optional ones omitted when empty).
- **Acceptance criteria:**
  - [ ] Tests: 200 with the statuses; 503 when the provider is down; 403 for a customer; 401 without credentials.

### [ ] T8 — OpenAPI, changelog and contract tests (~5 min)

- **Side:** back
- **Layer:** docs
- **Files:** `docs/api/openapi.yaml`, `docs/api/CHANGELOG.md`, `schemathesis.toml`
- **Depends on:** T7
- **What to do:**
  1. Path and schemas with examples.
  2. `CurrencyLedgerTotals` and `LedgerTotals` with the new fields.
  3. `info.version` 2.8.0 → **2.9.0** (only additions, ADR 0014) and the changelog entry.
  4. 503 declared for the new operation in `schemathesis.toml`.
- **Acceptance criteria:**
  - [ ] `npx @redocly/cli lint docs/api/openapi.yaml` without errors; `node scripts/contract-test.mjs` passes.

### [x] T9 — Web: «Revalorizar ahora» (~10 min)

- **Side:** web
- **Layer:** adapter.in (web)
- **Files:** `RevaluationWebController.java`, `RevaluationWebControllerTests.java`
- **Depends on:** T0
- **What to do:**
  1. `POST /bank/general-ledger/revaluations` against a stub of `RevaluationCommands`; back to the ledger with a notice: how many currencies were revalued, or that nothing changed, or the error notice when the provider is down.
- **Acceptance criteria:**
  - [x] Tests: success notice, nothing-to-do notice, provider-down notice, 403 page for a customer.

### [ ] T10 — Web: columns, totals and texts (~10 min)

- **Side:** web
- **Layer:** adapter.in (web)
- **Files:** `templates/bank/general-ledger.html`, `messages*.properties` (es, en, ca, eu), `GeneralLedgerWebControllerTests.java`
- **Depends on:** T9
- **What to do:**
  1. On each foreign-currency row: the accumulated revaluation, and the last rate and date (or «Sin revalorizar»).
  2. «Revalorizar ahora» button, and the two new totals in «Cuentas del banco».
  3. Texts first in Spanish, then translated (ADR 0029).
- **Acceptance criteria:**
  - [ ] Tests: the page shows the columns, the button and the totals; `TemplatesTextTests` and `TemplatesCspTests` green.

### [ ] T11 — Integration of both sides (~10 min)

- **Side:** both
- **Layer:** tests
- **Files:** `FxRevaluationEndToEndTests.java`
- **Depends on:** T8, T10
- **What to do:**
  1. With the real service, the database and a test provider whose rate can change:
     - a 100 GBP exchange at 1.17;
     - the rate moves to 1.19 and the administrator revalues on the web: +2.00 € gain;
     - a second pass through REST with the same rate books nothing;
     - the rate drops to 1.16 on a new date: a 3.00 € loss;
     - the ledger stays balanced and reconciled;
     - a customer gets 403 on both sides.
- **Acceptance criteria:**
  - [ ] Test green; `./mvnw verify` green.

### [ ] T12 — Documentation (~10 min)

- **Side:** both
- **Layer:** docs
- **Files:** `docs/adr/0035-fx-position-revaluation.md` (+ README), `docs/dominio/glosario.md`, `docs/arquitectura/threat-model.md`, `docs/arquitectura/fase-2-hexagonal.md`, `docs/ia/*`
- **Depends on:** T11
- **What to do:**
  1. ADR 0035, covering:
     - the decisions: the revaluation entry, the idempotent source by rate date, nothing booked without every rate, a daily pass and the button, the screen without provider calls;
     - the alternatives: one net account, reversing each revaluation the next day, live values on the screen.
  2. Glossary: R45 and R46 with their tests; revaluation, unrealized FX gain and loss.
  3. Threat model: the provider's rate now moves the books (tampering already covered by D8; a wrong rate is corrected by the next revaluation).
  4. Phase 2 design, project status, `decisiones.md`, `pendientes.md`, `historial.md`.
- **Acceptance criteria:**
  - [ ] Every rule in the glossary names a test that exists.

## Global acceptance criteria

**Specific:**

- [ ] The administrator revalues the foreign-currency position on the web and through the REST API, and a daily pass at 17:00 Madrid time does it on its own.
- [ ] A gain or loss is booked once per currency and rate date; nothing is booked if the provider cannot give every rate.
- [ ] The ledger screen shows, per foreign currency, the accumulated revaluation and the last rate and date, without calling the provider; debits = credits and the reconciliation (R42) hold.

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

- **The demo provider has a fixed table.** In `demo` and locally, `FakeExchangeRateProvider` always answers the 4 December rates, so a revaluation there finds no difference (or one only after manual entries). The behaviour is shown in the tests with a changeable test provider; on Render, Frankfurter gives real moving rates.
- **Same-day exchanges after a revaluation.** An exchange booked after the day's revaluation is already at that day's market rate, so it is revalued only with the next rate date.
- **Scheduler on several instances.** Render runs one instance; with more, two passes would race and the unique source would keep one entry (the other is "already revalued").
- **Rounding.** The target value is rounded to cents per currency, so a revaluation can leave a 0.01 € difference against an exact computation; that is the accepted R12 rounding.
