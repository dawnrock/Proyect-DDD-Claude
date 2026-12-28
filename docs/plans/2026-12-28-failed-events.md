# Plan: alert on undelivered events and let the administrator retry them

- **Issue:** [#298](https://github.com/dawnrock/Proyect-DDD-Claude/issues/298)
- **Type:** feature
- **Phase:** 2 · Hexagonal architecture
- **Base branch:** `Hexagonal`
- **Date:** 2026-12-28
- **Status:** draft
- **Total estimate:** ~45 min (T0 + 7 tasks)

## Goal

An event that fails five times in the outbox is given up in silence: a log line, a row with `failed_at`, and a general ledger that no longer matches the accounts. The administrator must be told (Telegram) and must be able to deliver it again from «Libro mayor», without touching the database.

### Out of scope

- **REST API.** Retrying is a person's decision on the web; the contract does not change. It can be added later over the same input ports.
- **Waiting longer between attempts.** The five attempts still happen in about ten seconds. With an alert and a retry button a short outage is recoverable (see the questions).
- **Showing the cause on the page.** `last_error` is an internal message in Spanish and exception messages are never shown (ADR 0029). It stays in the log and in the database.
- Retrying one event at a time, discarding an event, and delivery with several instances.

## Context

What the code does today and what the design rests on:

- **The relay never touches failed rows** (`findByPublishedAtIsNullAndFailedAtIsNull…`), so putting them back means `attempts = 0` and `failed_at = null`. The relay delivers them on its next pass, in their own transactions. No migration: the columns exist since `V2`.
- **Retrying is safe.** The delivery transaction of a failed event was rolled back, and the ledger books each source once (`existsFor` plus the unique index, R42). The other two consumers only write to the log.
- **Output adapters may only know interfaces of `application`** (`outputAdaptersOnlyKnowApplicationThroughItsPorts`), so the output port returns a read-only interface, `FailedEvent`, and the service turns it into the view `record`.
- **`SecurityAlerts` is not reused as it is:** its text says «Seguridad · X se ha repetido N veces». A new port, `DeliveryAlerts`, is implemented in the same adapter package, and the sending (asynchronous, 5 s, never throws, never logs the token) moves to a shared class.
- **`/bank/**` is already for the administrator only;** the service checks `caller.admin()` again, like the rest of the ledger.
- `retry` takes no id: it puts **all** the failed events back. One outage usually fails many, and an event that cannot be delivered simply fails again and alerts again.

| Layer / package | File | Change |
| --------------- | ---- | ------ |
| `application` | `FailedEventQueries`, `FailedEventCommands` | Input ports: `failedEvents(caller)`, `retryFailedEvents(caller)` |
| `application` | `FailedEventService`, `FailedEventsSummary`, `FailedEventSummary` | Use cases and views |
| `application` | `FailedEvents`, `FailedEvent`, `DeliveryAlerts` | Output ports and the read-only row |
| `application` | `ForbiddenOperationException` | `manageFailedEvents()` |
| `adapter.out.event` | `OutboxFailedEvents`, `OutboxEventJpaRepository`, `OutboxEventEntity`, `OutboxRelay`, `OutboxProperties` | Implements the port; the relay alerts |
| `adapter.out.telegram` | `TelegramBot` (extracted), `TelegramDeliveryAlerts` | Implements the alert |
| `config` | `GeneralLedgerConfiguration` | Builds the service |
| `adapter.in.web` | `FailedEventsWebController`, `GeneralLedgerPage`, `bank/general-ledger.html`, `i18n/messages*.properties` | The section and its button |
| docs | contract, ADR 0021, threat model, glossary, analyses, phase-2 design | See T7 |

## Tasks

### [ ] T0 — Contract (~5 min)

- **Side:** both
- **Layer:** application · docs
- **Files:** `docs/contracts/failed-events.md`, the types of `application` without logic
- **Depends on:** —
- **What to do:**
  1. Write the contract with the template:
     - `FailedEventsSummary failedEvents(Caller)`: `total` and `latest`, at most 20, newest failure first.
     - `FailedEventSummary`: `type` (logical name, `MoneyDeposited`), `accountId`, `occurredOn`, `failedAt`.
     - `int retryFailedEvents(Caller)`: how many were put back; `0` if there were none.
     - Error: `ForbiddenOperationException` (`error.forbidden.failed-events`) for whoever is not an administrator → 403. No REST.
  2. Create the types; `backend-dev` and `web-dev` review and agree on it.
- **Acceptance criteria:**
  - [ ] Contract agreed and frozen in a commit; `./mvnw verify` compiles against it.

### [ ] T1 — Use cases (~5 min)

- **Side:** back
- **Layer:** application, config
- **Files:** `FailedEventService`, `GeneralLedgerConfiguration`, `FailedEventServiceTests`
- **Depends on:** T0
- **What to do:**
  1. Test first with an in-memory double of `FailedEvents`: total and latest, retry returns the number, a customer gets `ForbiddenOperationException` in both.
  2. Each operation runs in the unit of work. The retry leaves an audit line in the log: who and how many.
- **Acceptance criteria:**
  - [ ] `FailedEventServiceTests` passes, without Spring.

### [ ] T2 — The outbox puts failed events back (~5 min)

- **Side:** back
- **Layer:** adapter.out
- **Files:** `OutboxFailedEvents`, `OutboxEventJpaRepository`, `OutboxEventEntity`, `OutboxFailedEventsTests`
- **Depends on:** T0
- **What to do:**
  1. `OutboxFailedEvents` (package-private) implements the port over the JPA repository: count, latest and put back (`attempts = 0`, `failed_at = null`; `last_error` stays as the trace of the previous failure).
  2. Published and pending rows never change.
- **Acceptance criteria:**
  - [ ] A test takes an event to `failed_at`, puts it back, and the next `relayPending()` delivers it.

### [ ] T3 — Telegram delivery alert (~5 min)

- **Side:** back
- **Layer:** adapter.out
- **Files:** `TelegramBot`, `TelegramSecurityAlerts`, `TelegramDeliveryAlerts`, `TelegramDeliveryAlertsTests`
- **Depends on:** T0
- **What to do:**
  1. Extract the sending to `TelegramBot` without changing behaviour: `TelegramSecurityAlertsTests` passes without edits to its assertions.
  2. `TelegramDeliveryAlerts` sends «⚠️ Eventos · N sin entregar tras agotar los intentos. Revísalos en Libro mayor». Only the number: no account, no type, no error text.
- **Acceptance criteria:**
  - [ ] The text carries no personal data, and a Telegram that is down or answers 500 never throws.

### [ ] T4 — The relay alerts, without flooding (~10 min)

- **Side:** back
- **Layer:** adapter.out
- **Files:** `OutboxRelay`, `OutboxProperties`, `application.properties`, `OutboxRelayTests`
- **Depends on:** T2, T3
- **What to do:**
  1. When an event is given up during a pass, the relay notes that there is something to announce. At the end of the pass it alerts **once**, with the total of failed events.
  2. After an alert it stays silent for `app.events.outbox.alert-silence` (10 min, as the security alerts). What fails meanwhile is announced in the first pass after the silence, so nothing stays unannounced while the application runs.
  3. An alert that throws only leaves a warning in the log.
- **Acceptance criteria:**
  - [ ] Three events given up in one pass produce one alert; another one within the silence produces a second alert only when it ends (with `MutableClock`).
  - [ ] With an alert port that throws, the other events of the pass are delivered.

### [ ] T5 — The section in «Libro mayor» (~10 min)

- **Side:** web
- **Layer:** adapter.in
- **Files:** `FailedEventsWebController`, `GeneralLedgerPage`, `bank/general-ledger.html`, `i18n/messages*.properties`, `FailedEventsWebControllerTests`, `GeneralLedgerWebControllerTests`
- **Depends on:** T0
- **What to do:**
  1. Below «Conciliación», only if `total > 0`: a warning with the total, a table (event, account with its link, date, failed on) and the button «Reintentar».
  2. `POST /bank/general-ledger/failed-events/retry` → redirect to the page with the notice «N eventos se entregarán en unos segundos», or «No había eventos que reintentar».
  3. A readable name for each of the six event types, in the four languages, with a test that no registered type lacks its name.
- **Acceptance criteria:**
  - [ ] Without failed events the page has no new section.
  - [ ] The administrator retries with a redirect; a customer gets 403, and without the CSRF token too.

### [ ] T6 — End to end (~5 min)

- **Side:** both
- **Layer:** tests
- **Files:** `FailedEventsEndToEndTests`
- **Depends on:** T1, T4, T5
- **What to do:**
  1. With a ledger listener that fails until told otherwise: deposit, five passes, one alert, the page shows the event and «Pendiente de conciliar»; the consumer recovers, the administrator retries on the web, one pass, and the page shows «Cuadran» with a single entry for that deposit.
- **Acceptance criteria:**
  - [ ] The test passes, and fails if the retry does not reset `attempts` (checked by breaking it).

### [ ] T7 — Documentation (~5 min)

- **Side:** both
- **Layer:** docs
- **Files:** ADR 0021 (amendment), `threat-model.md` (D5, D11, D15, flow F11 and «Last reviewed»), `glosario.md` (undelivered event / evento sin entregar), `fase-2-hexagonal.md`, both analyses, `pendientes.md`
- **Depends on:** T6
- **What to do:**
  1. The analyses: the new ports and `app.events.outbox.alert-silence` in the technical one, whose debt entry about this goes away; the two use cases and the error in the functional one.
  2. `pendientes.md`: «Event outbox» and «General ledger» no longer say that there is no alert, screen or retry.
- **Acceptance criteria:**
  - [ ] `node scripts/check-analysis-docs.mjs` passes and no document says that a failed event cannot be retried.

## Global acceptance criteria

**Specific:**

- [ ] An event given up sends one alert without personal data, and many in a row do not send one each.
- [ ] The administrator retries from the web and the ledger reconciles, with one entry per event.
- [ ] A customer can neither see nor retry undelivered events.
- [ ] The page looked at in the browser with and without undelivered events, also at phone width.

**Fixed:**

- [ ] All tasks and their criteria are checked.
- [ ] `./mvnw verify` ends in `BUILD SUCCESS` (JUnit + ArchUnit + static analysis).
- [ ] `./mvnw spring-boot:run` starts and `GET /actuator/health` returns `{"status":"UP"}`.
- [ ] The phase architecture is respected (hexagonal: dependencies point to the hexagon), verified by ArchUnit.
- [ ] The domain only depends on the JDK (rule D1, which also rejects Lombok; ADR 0009 and 0026), verified by ArchUnit.
- [ ] New tests follow `src/test/CLAUDE.md` (method name in English camelCase + `@DisplayName` in Spanish).
- [ ] No dependencies added beyond the planned ones (or justified in an ADR).
- [ ] If the API changes: n/a (no REST).
- [ ] Every new user-facing text has its key in `i18n/messages.properties` and in every `messages_*.properties` (ADR 0029).
- [ ] Public and protected production code has its Javadoc in Spanish (ADR 0036; Checkstyle).
- [ ] If it touches security: `docs/arquitectura/threat-model.md` updated (ADR 0030).
- [ ] Any new business term is in `docs/dominio/glosario.md`.
- [ ] Documentation written or changed by this plan is in English, except `docs/analysis/` (Spanish, `CLAUDE.md`).
- [ ] Project status updated: issue status and next step in `docs/ia/estado-del-proyecto.md` (kept short), new decisions in `decisiones.md`, pending items in `pendientes.md` and a row in `historial.md`.

## Risks and open questions

- **Question: do we also wait longer between attempts?** Recommended: not now. Five attempts in ten seconds are few for an outage of minutes, but the only consumer that matters today, the ledger, uses the same database as the outbox, so if the database is down no attempt is counted. It becomes worth it with a consumer that calls an external service (e-mail).
- **Alerts lost on a restart.** If the application stops during the ten minutes of silence, what failed meanwhile is not announced; the page still shows it.
- **Same bot as the CI and the security alerts** (the user's decision of 2026-12-04): nothing to configure on Render.
- **Render check for the user, at the end:** open «Libro mayor» after the deploy. If undelivered events appear, they were there before, and the button is the way to fix them.
