# Plan: Threat model up to date with the OWASP Top 10:2025

- **Issue:** [#280](https://github.com/dawnrock/Proyect-DDD-Claude/issues/280)
- **Type:** refactor (documentation only)
- **Phase:** 2 · Hexagonal architecture
- **Base branch:** `Hexagonal`
- **Date:** 2026-12-28
- **Status:** done
- **Total estimate:** ~40 min (5 tasks)

## Goal

`docs/arquitectura/threat-model.md` maps the application against the OWASP Top 10 of 2021, which the [2025 edition](https://owasp.org/Top10/2025/) replaces. The model moves to the 2025 categories, reviews the new one (A10, mishandling of exceptional conditions) against the real behaviour, and corrects what it says about outbound calls. **No production code changes**: a gap found here gets a row and its own issue (ADR 0030).

### Out of scope

- Fixing the gap of T3 (unexpected errors without a page or a `ProblemDetail` of our own): it goes to its own issue, created with the user's "yes".
- Rewriting the 2021 numbers in accepted ADRs, `decisiones.md`, the comments of `ci.yml`, `dependabot.yml` and `scripts/`: they were right when written. T4 adds the equivalence instead.
- Reviewing the project against ASVS or the API Security Top 10.

## Context

| Layer / package | File | Change |
| --------------- | ---- | ------ |
| `docs` | `docs/arquitectura/threat-model.md` | Flow F11, diagram, new rows, «Not applicable», Top 10 map |
| `docs` | `docs/ia/pendientes.md` | The «diagram does not draw F10» entry goes away; the new gap is noted |
| `docs` | `docs/ia/estado-del-proyecto.md`, `docs/ia/historial.md` | Project status |

**What changed in the Top 10** (read in the [OWASP/Top10](https://github.com/OWASP/Top10/tree/master/2025) repository):

| 2025 | 2021 | Rows of the model |
| ---- | ---- | ----------------- |
| A01 Broken Access Control (now includes SSRF) | A01, A10 | W12, W14, W17, P12; SSRF: not applicable |
| A02 Security Misconfiguration | A05 | W8, W9, W16, W17, D4, P9 |
| A03 Software Supply Chain Failures (wider than before) | A06 | S1, S2, S6, S7, S8 |
| A04 Cryptographic Failures | A02 | W5, P1, D1 |
| A05 Injection | A03 | W7, P5, D2, S9 |
| A06 Insecure Design | A04 | The model itself (ADR 0030) and its accepted risks |
| A07 Authentication Failures | A07 | W1-W5, W16, P1-P4 |
| A08 Software or Data Integrity Failures | A08 | S1, S4, S5, S8, D5 |
| A09 Security Logging & Alerting Failures | A09 | W10, P7 (ADR 0031) |
| A10 Mishandling of Exceptional Conditions (new) | — | W11, P8 (messages), P4 (fails open), P11, D5, D6, D8, D9, D13, and the new rows of T3 (D3 was left out in the review: it is about concurrency) |

**Outbound calls today** (the model only names Auth0 in «Not applicable»):

| Destination | Where | Who fixes the host |
| ----------- | ----- | ------------------ |
| Auth0 | Spring Security | Configuration, `APP_AUTH_AUTH0_*` |
| Frankfurter | `FrankfurterExchangeRateProvider` (JDK `HttpClient`) | Configuration, `app.exchange-rates.base-url`; only the currency codes vary |
| Telegram | `TelegramSecurityAlerts` (JDK `HttpClient`) | A constant, `https://api.telegram.org` |

No client follows redirects (the default of `HttpClient`), so SSRF still does not apply; only its reason is out of date. The Telegram call has no flow in the model.

**Unexpected errors, tried on 2026-12-28** with a scratch test (a mocked `CheckingAccountQueries` that throws `IllegalStateException`, not committed):

| Channel | Answer | Expected by our own rules |
| ------- | ------ | ------------------------- |
| Web, `GET /` | 500 with Spring Boot's «Whitelabel Error Page», in English and without the layout | A translated page like `error/403` and `error/404` |
| API, `GET /api/accounts` | 500 with Spring Boot's JSON (`timestamp`, `status`, `error`, `path`) | `ProblemDetail` with a stable `code` |

Neither shows the exception message, so W11 and P8 stay covered. It is CWE-756 (missing custom error page), one of those A10:2025 lists.

## Tasks

### [x] T1 — Outbound calls: flow F11 and the SSRF reason (~5 min)

- **Layer:** docs
- **Files:** `docs/arquitectura/threat-model.md`
- **Depends on:** —
- **What to do:**
  1. Add flow **F11 · Application → Telegram Bot API** to the flow table: event type, count and time window out, no personal data (ADR 0031); the bot token travels in the URL; TLS; boundary B3.
  2. Rewrite the SSRF entry of «Not applicable» with the three destinations above, who fixes each host, and that no redirects are followed. Title: «Server-side request forgery (part of A01:2025)».
- **Acceptance criteria:**
  - [x] Every use of `HttpClient` in `src/main/java` has its flow in the table (`git grep -l "HttpClient.newBuilder" src/main/java`).
  - [x] The entry no longer says that there is no HTTP client besides Spring Security's.

### [x] T2 — Draw F10 and F11 in the diagram (~10 min)

- **Layer:** docs
- **Files:** `docs/arquitectura/threat-model.md`, `docs/ia/pendientes.md`
- **Depends on:** T1
- **What to do:**
  1. Add Frankfurter and Telegram to the Mermaid diagram as external services in B3, with their arrows (F10, F11), in the same grayscale.
  2. Render it and **show it to the user before committing** (agreement in `pendientes.md`).
  3. Remove the «does not draw F10 yet» entry from `pendientes.md`.
- **Acceptance criteria:**
  - [x] The diagram renders without errors and has every flow of the table, F1 to F11.
  - [x] The user has seen it.

### [x] T3 — Review A10: rows for what fails (~10 min)

- **Layer:** docs
- **Files:** `docs/arquitectura/threat-model.md`, `docs/ia/pendientes.md`
- **Depends on:** T1
- **What to do:**
  1. Web and API rows (W18, P13): an unexpected error gets the framework's answer. Status **open**, with the issue the user approves; without one, **accepted** with its reason and its `pendientes.md` entry.
  2. Data row (D14): a use case fails half-way. The unit of work rolls everything back, outbox included (`TransactionalUnitOfWork`, ADR 0019, ADR 0021). Status **covered**.
  3. Row for F11 (D15): Telegram is down or slow, and an alert is lost. Asynchronous, with a 5-second timeout and a warning in the log; the security event itself is already in the log. Check in `TelegramSecurityAlerts` and `SecurityEvents` before writing it.
  4. Update «Open threats» to match.
- **Acceptance criteria:**
  - [x] Every new row has a status and a link to a class, a test, an ADR or an issue.
  - [x] «Open threats» lists the same rows as the tables marked **open**.

### [x] T4 — Top 10 map of 2025 (~10 min)

- **Layer:** docs
- **Files:** `docs/arquitectura/threat-model.md`
- **Depends on:** T3
- **What to do:**
  1. Replace «OWASP Top 10 (2021) map» with the 2025 one: the table of «Context» plus the rows of T3 (columns: 2025 category, its 2021 number, where).
  2. One sentence before the table: documents, comments and issues before 2026-12-28 cite the 2021 numbers, and the second column translates them.
  3. Write «OWASP A04:2021» in the header, where the issue is cited, and set «Last reviewed».
- **Acceptance criteria:**
  - [x] The ten categories of 2025 are there, each with rows or a reason.
  - [x] Every row the 2021 map cited is still in the new one.
  - [x] Every row number the map cites exists in the tables.

### [x] T5 — Project status (~5 min)

- **Layer:** docs
- **Files:** `docs/ia/estado-del-proyecto.md`, `docs/ia/historial.md`
- **Depends on:** T1-T4
- **What to do:**
  1. Row in `historial.md`; `estado-del-proyecto.md` with the closed issue and the next step.
- **Acceptance criteria:**
  - [x] The «Estado del proyecto actualizado» check of the CI passes.

## Global acceptance criteria

**Specific:**

- [x] The map uses the ten categories of 2025, and each one links its rows or says why it does not apply.
- [x] A10 is reviewed against the rows about failures, and what was missing has its row.
- [x] The SSRF entry names every real outbound call.
- [x] Older documents that cite 2021 categories can still be understood.
- [x] `git diff --stat origin/Hexagonal` only shows files under `docs/`.

**Fixed:**

- [x] All tasks and their criteria are checked.
- [x] `./mvnw verify` ends in `BUILD SUCCESS` (JUnit + ArchUnit + static analysis).
- [x] `./mvnw spring-boot:run` starts and `GET /actuator/health` returns `{"status":"UP"}`: n/a (no code changes).
- [x] The phase architecture is respected, verified by ArchUnit: n/a (no code changes).
- [x] The domain only depends on the JDK (rule D1): n/a (no code changes).
- [x] New tests follow `src/test/CLAUDE.md`: n/a (no tests).
- [x] No dependencies added beyond the planned ones.
- [x] OpenAPI contract: n/a (the API does not change).
- [x] New user-facing texts in every `messages_*.properties`: n/a.
- [x] Javadoc in Spanish: n/a (no code changes).
- [x] `docs/arquitectura/threat-model.md` updated (ADR 0030): it is the goal of the plan.
- [x] Any new business term is in `docs/dominio/glosario.md`: n/a.
- [x] Documentation written or changed by this plan is in English.
- [x] Project status updated: `estado-del-proyecto.md`, `pendientes.md` and a row in `historial.md`.

## Risks and open questions

- **Answered (2026-12-28):** the user said yes: #282. The question was: create an issue for the unexpected errors (a translated `error/500` page, a `ProblemDetail` for the API's 500 and its contract entry)? Recommended: yes, as a separate issue, small and with code. T3 needs the answer.
- S1 and S8 appear in both A03 and A08, because OWASP itself overlaps the two for CI pipelines. The map repeats them on purpose.
