# Plan: alert on undelivered events and let the administrator retry them

- **Issue:** [#298](https://github.com/dawnrock/Proyect-DDD-Claude/issues/298)
- **Type:** feature
- **Phase:** 2 · Hexagonal architecture
- **Base branch:** `Hexagonal`
- **Date:** 2026-12-28
- **Status:** in progress
- **Total estimate:** ~55 min (T0 + 8 tasks)

## Goal

An event that fails five times in the outbox is given up in silence: a log line, a row with `failed_at`, and a general ledger that no longer matches the accounts. The administrator must be told (Telegram) and must be able to deliver it again from «Libro mayor», without touching the database. The attempts, which today are used up in about ten seconds, are also spread over half an hour, so that a short outage solves itself (the user's decision, 2026-12-28).

### Out of scope

- **REST API.** Retrying is a person's decision on the web; the contract does not change. It can be added later over the same input ports.
- **Showing the cause on the page.** `last_error` is an internal message in Spanish and exception messages are never shown (ADR 0029). It stays in the log and in the database.
- Retrying one event at a time, discarding an event, and delivery with several instances.

## Context

What the code does today and what the design rests on:

- **Still five attempts, with a wait after each failure: 10 s, 1 min, 5 min and 30 min** (about 36 minutes in total). The list is one property, `app.events.outbox.retry-delays`, and it replaces `max-attempts`: the attempts are the delays plus one, so the two can never disagree. A row that waits holds its time in a new column, `next_attempt_at` (Flyway `V8`, nullable: the rows that exist today are due at once).
- **A waiting event does not hold back the ones behind it,** as today with a failed one. Nothing depends on the order: the ledger books each event by its own date and source.
- **Putting an event back** means `attempts = 0`, `failed_at = null` and `next_attempt_at = null`: the relay delivers it on its next pass, in its own transaction. The button puts back the events given up **and the ones waiting**, so nobody has to wait half an hour once the cause is fixed. It is one `update … where published_at is null`, so it never brings back an event that the relay has just delivered.
- **Retrying is safe.** The delivery transaction of a failed event was rolled back, and the ledger books each source once (`existsFor` plus the unique index, R42). The other two consumers only write to the log.
- **Output adapters may only know interfaces of `application`** (`outputAdaptersOnlyKnowApplicationThroughItsPorts`), so the output port returns a read-only interface, `FailedEvent`, and the service turns it into the view `record`.
- **`SecurityAlerts` is not reused as it is:** its text says «Seguridad · X se ha repetido N veces». A new port, `DeliveryAlerts`, is implemented in the same adapter package, and the sending (asynchronous, 5 s, never throws, never logs the token) moves to a shared class.
- **`/bank/**` is already for the administrator only;** the service checks `caller.admin()` again, like the rest of the ledger.
- `retry` takes no id: it puts them **all** back. One outage usually fails many, and an event that cannot be delivered simply fails again and alerts again.

| Layer / package | File | Change |
| --------------- | ---- | ------ |
| `application` | `FailedEventQueries`, `FailedEventCommands` | Input ports: `failedEvents(caller)`, `retryFailedEvents(caller)` |
| `application` | `FailedEventService`, `FailedEventsSummary`, `FailedEventSummary` | Use cases and views |
| `application` | `FailedEvents`, `FailedEvent`, `DeliveryAlerts` | Output ports and the read-only row |
| `application` | `ForbiddenOperationException` | `manageFailedEvents()` |
| `db/migration` | `V8__outbox_retry_delay.sql` | Column `next_attempt_at` |
| `adapter.out.event` | `OutboxFailedEvents`, `OutboxEventJpaRepository`, `OutboxEventEntity`, `OutboxRelay`, `OutboxProperties` | Implements the port; the relay waits between attempts and alerts |
| `adapter.out.telegram` | `TelegramBot` (extracted), `TelegramDeliveryAlerts` | Implements the alert |
| `config` | `GeneralLedgerConfiguration` | Builds the service |
| `adapter.in.web` | `FailedEventsWebController`, `GeneralLedgerPage`, `bank/general-ledger.html`, `i18n/messages*.properties` | The section and its button |
| docs | contract, ADR 0021, threat model, glossary, analyses, phase-2 design | See T8 |

## Tasks

### [x] T0 — Contract (~5 min)

- **Side:** both
- **Layer:** application · docs
- **Files:** `docs/contracts/failed-events.md`, the types of `application` without logic
- **Depends on:** —
- **What to do:**
  1. Write the contract with the template:
     - `FailedEventsSummary failedEvents(Caller)`: `failed` (given up), `retrying` (failed at least once and still waiting) and `latest`, at most 20 of both, newest first.
     - `FailedEventSummary`: `type` (logical name, `MoneyDeposited`), `accountId`, `occurredOn` and `nextAttemptAt`, empty if it was given up.
     - `int retryFailedEvents(Caller)`: how many were put back; `0` if there were none.
     - Error: `ForbiddenOperationException` (`error.forbidden.failed-events`) for whoever is not an administrator → 403. No REST.
  2. Create the types; The two sides are done by one implementer, in sequence (the user's decision, 2026-12-28), so there is no round of reviews.
- **Acceptance criteria:**
  - [x] Contract agreed and frozen in a commit; `./mvnw verify` compiles against it.

### [x] T1 — Use cases (~5 min)

- **Side:** back
- **Layer:** application, config
- **Files:** `FailedEventService`, `GeneralLedgerConfiguration`, `FailedEventServiceTests`
- **Depends on:** T0
- **What to do:**
  1. Test first with an in-memory double of `FailedEvents`: both counts and latest, retry returns the number, a customer gets `ForbiddenOperationException` in both.
  2. Each operation runs in the unit of work. The retry leaves an audit line in the log: who and how many.
- **Acceptance criteria:**
  - [x] `FailedEventServiceTests` passes, without Spring.

### [x] T2 — Wait between attempts (~10 min)

- **Side:** back
- **Layer:** adapter.out
- **Files:** `V8__outbox_retry_delay.sql`, `OutboxEventEntity`, `OutboxEventJpaRepository`, `OutboxRelay`, `OutboxProperties`, `application.properties`, `OutboxRelayTests`
- **Depends on:** T0
- **What to do:**
  1. Test first, with `MutableClock`: after a failure the event is not delivered before its wait, it is delivered once the wait has passed, and the fifth failure gives it up.
  2. `retry-delays=10s,1m,5m,30m` replaces `max-attempts`; an empty list means a single attempt, and a negative delay stops the start with a clear message.
  3. The pending query only takes rows that are due; the index of `V2` is recreated with the new column if the plan of the query needs it.
- **Acceptance criteria:**
  - [x] The five attempts happen at 0 s, 10 s, 1 min 10 s, 6 min 10 s and 36 min 10 s, and the events behind are delivered meanwhile.
  - [x] `V8` applies over a database with rows of every state (pending, published, given up).

### [x] T3 — The outbox puts failed events back (~5 min)

- **Side:** back
- **Layer:** adapter.out
- **Files:** `OutboxFailedEvents`, `OutboxEventJpaRepository`, `OutboxEventEntity`, `OutboxFailedEventsTests`
- **Depends on:** T2
- **What to do:**
  1. `OutboxFailedEvents` (package-private) implements the port over the JPA repository: the two counts, latest and put back, with one update; `last_error` stays as the trace of the previous failure.
  2. Published rows, and pending ones that have not failed, never change.
- **Acceptance criteria:**
  - [x] An event given up and another one waiting are put back, and the next `relayPending()` delivers both.

### [x] T4 — Telegram delivery alert (~5 min)

- **Side:** back
- **Layer:** adapter.out
- **Files:** `TelegramBot`, `TelegramSecurityAlerts`, `TelegramDeliveryAlerts`, `TelegramDeliveryAlertsTests`
- **Depends on:** T0
- **What to do:**
  1. Extract the sending to `TelegramBot` without changing behaviour: `TelegramSecurityAlertsTests` passes without edits to its assertions.
  2. `TelegramDeliveryAlerts` sends «⚠️ Eventos · N sin entregar tras agotar los intentos. Revísalos en Libro mayor». Only the number: no account, no type, no error text.
- **Acceptance criteria:**
  - [x] The text carries no personal data, and a Telegram that is down or answers 500 never throws.

### [x] T5 — The relay alerts, without flooding (~10 min)

- **Side:** back
- **Layer:** adapter.out
- **Files:** `OutboxRelay`, `OutboxProperties`, `application.properties`, `OutboxRelayTests`
- **Depends on:** T3, T4
- **What to do:**
  1. When an event is given up during a pass, the relay notes that there is something to announce. At the end of the pass it alerts **once**, with the total of failed events.
  2. After an alert it stays silent for `app.events.outbox.alert-silence` (10 min, as the security alerts). What fails meanwhile is announced in the first pass after the silence, so nothing stays unannounced while the application runs.
  3. An alert that throws only leaves a warning in the log.
- **Acceptance criteria:**
  - [x] Three events given up in one pass produce one alert; another one within the silence produces a second alert only when it ends (with `MutableClock`).
  - [x] With an alert port that throws, the other events of the pass are delivered.

### [x] T6 — The section in «Libro mayor» (~10 min)

- **Side:** web
- **Layer:** adapter.in
- **Files:** `FailedEventsWebController`, `GeneralLedgerPage`, `bank/general-ledger.html`, `i18n/messages*.properties`, `FailedEventsWebControllerTests`, `GeneralLedgerWebControllerTests`
- **Depends on:** T0
- **What to do:**
  1. Below «Conciliación», only if there are any: a warning with how many were given up and how many are still being retried, a table (event, account with its link, date, and next attempt or «Sin más intentos») and the button «Reintentar».
  2. `POST /bank/general-ledger/failed-events/retry` → redirect to the page with the notice «N eventos se entregarán en unos segundos», or «No había eventos que reintentar».
  3. A readable name for each of the six event types, in the four languages, with a test that no registered type lacks its name.
- **Acceptance criteria:**
  - [x] Without events given up or waiting, the page has no new section.
  - [x] The administrator retries with a redirect; a customer gets 403, and without the CSRF token too.

### [x] T7 — End to end (~5 min)

- **Side:** both
- **Layer:** tests
- **Files:** `FailedEventsEndToEndTests`
- **Depends on:** T1, T5, T6
- **What to do:**
  1. With a ledger listener that fails until told otherwise: deposit, five attempts moving the clock, one alert, the page shows the event and «Pendiente de conciliar»; the consumer recovers, the administrator retries on the web, one pass, and the page shows «Cuadran» with a single entry for that deposit.
- **Acceptance criteria:**
  - [x] The test passes. That the retry resets `attempts` is checked, by breaking it, in `OutboxFailedEventsTests`: one good delivery does not show it here.

### [x] T8 — Documentation (~5 min)

- **Side:** both
- **Layer:** docs
- **Files:** ADR 0021 (amendment: waits, alert and retry), `threat-model.md` (D5, D11, D15, flow F11 and «Last reviewed»), `glosario.md` (undelivered event / evento sin entregar), `fase-2-hexagonal.md`, both analyses, `pendientes.md`
- **Depends on:** T7
- **What to do:**
  1. The analyses: the new ports and `app.events.outbox.alert-silence` in the technical one, whose debt entry about this goes away; the two use cases and the error in the functional one.
  2. `pendientes.md`: «Event outbox» and «General ledger» no longer say that there is no alert, screen or retry.
- **Acceptance criteria:**
  - [x] `node scripts/check-analysis-docs.mjs` passes and no document says that a failed event cannot be retried.

### [x] T9 — Corrections from the review (~10 min)

- **Side:** both
- **Layer:** adapter.out, docs
- **Files:** `OutboxRelay`, `OutboxEventJpaRepository`, `messages.properties`, ADR 0021, functional analysis, glossary
- **Depends on:** T8
- **What to do:**
  1. A retry that arrives while the relay records a failure of the same event was overwritten: the relay now locks the row while it records it. The two counts leave out published rows.
  2. Texts: «evento» everywhere on the page, five attempts (not five retries), no mention of `max-attempts`.
- **Acceptance criteria:**
  - [x] A test provokes the race inside the relay, and fails without the lock.

## Global acceptance criteria

**Specific:**

- [ ] An event given up sends one alert without personal data, and many in a row do not send one each.
- [ ] The administrator retries from the web and the ledger reconciles, with one entry per event.
- [ ] A short outage solves itself: an event whose consumer recovers within the half hour is delivered without anybody doing anything, and no alert is sent.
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

- **The alert arrives half an hour later.** It is only sent when the attempts run out, about 36 minutes after the first failure. Meanwhile the page already says that the event is being retried. That is on purpose: an alert should mean that somebody has to act.
- **While Render sleeps the waits do not run.** The time is stored in the row, so on waking up the relay delivers what is due.
- **`APP_EVENTS_OUTBOX_MAX_ATTEMPTS`** is not set in the deployment guide; if it were set by hand on Render, it would stop having any effect.
- **Alerts lost on a restart.** If the application stops during the ten minutes of silence, what failed meanwhile is not announced; the page still shows it.
- **Same bot as the CI and the security alerts** (the user's decision of 2026-12-04): nothing to configure on Render.
- **Render check for the user, at the end:** open «Libro mayor» after the deploy. If undelivered events appear, they were there before, and the button is the way to fix them.
