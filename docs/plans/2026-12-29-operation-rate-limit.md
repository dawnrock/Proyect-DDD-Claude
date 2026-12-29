# Plan: Per-operation rate limit on money movements

- **Issue:** [#309](https://github.com/dawnrock/Proyect-DDD-Claude/issues/309)
- **Type:** feature
- **Phase:** 2 · Hexagonal architecture
- **Base branch:** `Hexagonal`
- **Date:** 2026-12-29
- **Status:** in progress
- **Total estimate:** ~90 min (10 tasks)

## Goal

Add defence-in-depth rate limiting to the money-operation endpoints (deposit, withdrawal, transfer, the admin manual journal entry, and account opening with a deposit) per client IP (IPv6 counted per /64) and per authenticated user, in the input adapters. Over-limit requests are rejected cheaply — HTTP 429 with `Retry-After` on REST (`ProblemDetail`), or the operation's own page with a message on the web — **without touching the account**, and each rejection is recorded as a security event (ADR 0031) so a sustained flood raises one alert through the `SecurityAlerts` port (Telegram), like the login/sign-up limits. This closes the residual left by the #307 pen test (threat **W20**: "No per-operation rate limit on the movements stays the accepted residual"): a client with a valid session (or a script holding one) can otherwise fire an unbounded burst of operations, each taking the global unit-of-work lock (D3, single instance) and degrading the service for everyone.

The limit reuses the in-memory sliding-window pattern already proven for the login (#130, ADR 0017) and sign-up (#131, ADR 0018) limits: `LimitKeys` for the IP key, `ClientIpResolver` for the real client IP behind Cloudflare/Render, a limiter modelled on `SignUpLimit`, its `@ConfigurationProperties`, and a `Translatable` exception translated per adapter exactly like `TooManyLoginAttemptsException` / `TooManySignUpsException`.

### Out of scope

- The domain and the application layer do not change: the limit is an input-adapter concern, like the login and sign-up limits (it sits in `adapter.in`, before delegating to the existing `MoneyMovementCommands` / manual-entry use cases).
- No shared or distributed store: counters stay in memory, single instance, resetting on restart — consistent with the accepted stance of W13/D3 (`pendientes.md` "Login attempt limit", "Sign-up limit").
- The customer self sign-up endpoint (`SignUpController`, web; the sign-up REST endpoint): it keeps the sign-up limit (#131, ADR 0018) and is **not** also covered by the operation limit, to avoid double-limiting the same request. Account opening that is not sign-up (admin opening and an existing customer opening another account) **is** in scope.
- Read-only queries (balances, general ledger): no account state changes and no heavy parse.
- This is **not** a team (`equipo`) plan: it is shared `adapter.in` infrastructure built as one cohesive unit (like #130/#131), not a back↔web application-layer contract. Implement with `/implement-plan`.

## Context

The reusable pieces already in `adapter.in`:

- `SignUpLimit` — in-memory sliding-window limiter keyed by `LimitKeys.of(ip)`, with per-IP and total caps, `tryReserve`/`release`/`lockedFor` and periodic pruning. The new limiter mirrors it but adds a **per-user** dimension and does not need the probe-failure tracking (every attempt counts, no reservation/release).
- `SignUpLimitProperties` — `@ConfigurationProperties(prefix = "app.security.sign-ups")` record with validation and defaults.
- `SignUpLimitCheck` — controller-facing wrapper over the limiter.
- `LimitKeys` — IPv4 as-is, IPv6 per /64.
- `ClientIpResolver` — the real client IP (trusted proxies). Web controllers already take `HttpServletRequest` for this (see `SignUpController`); REST uses the request/authentication details.
- `TooManyLoginAttemptsException` / `TooManySignUpsException implements Translatable` with `retryAfter()` and a `messageCode`.
- `RestExceptionHandler.tooManyRequests(Duration, ProblemDetail)` — builds the 429 with `Retry-After` in whole seconds (rounded up, never below one). New handler mirrors the existing two.
- Money-operation controllers already receive `Authentication` (→ username via `CurrentCaller.from`): web `DepositWebController`, `WithdrawalWebController`, `TransferWebController`, `ManualEntryWebController`, `OpenAccountWebController` (POST `/accounts/new`, admin), `AnotherAccountWebController` (POST `/accounts/another`, customer); REST `AccountController` (POST `/api/accounts` open-admin, `/{id}/deposits`, `/{id}/withdrawals`), `TransferController`, the manual-entry REST controller.
- Beans are built in `SecuritySupport` / `SecurityEventsSupport` (where `SignUpLimit` is created).

| Layer / package | File | Change |
| --------------- | ---- | ------ |
| `adapter.in` | `OperationRateLimitProperties.java` | New `@ConfigurationProperties(prefix = "app.security.operations")` record |
| `adapter.in` | `OperationRateLimit.java` | New in-memory sliding-window limiter, per IP + per user + total |
| `adapter.in` | `TooManyOperationsException.java` | New `Translatable` exception with `retryAfter()` |
| `adapter.in` | `OperationRateLimitCheck.java` | New controller-facing wrapper that records a security event and throws when locked |
| `adapter.in` | `SecurityEvent.java` | New enum constant `OPERATION_RATE_LIMITED` |
| `config` | `SecuritySupport.java` (or `SecurityEventsSupport`) | Build the new beans (like `SignUpLimit`) |
| `adapter.in.rest` | `RestExceptionHandler.java`, `AccountController.java` (open + deposit + withdrawal), `TransferController.java`, manual-entry controller | Call the check; map the exception to 429 |
| `adapter.in.web` | `DepositWebController`, `WithdrawalWebController`, `TransferWebController`, `ManualEntryWebController`, `OpenAccountWebController`, `AnotherAccountWebController` | Call the check; return the page with the message |
| `resources/i18n` | `messages.properties` + every `messages_*.properties` | New user-facing keys |
| `resources` | `application.properties` | `app.security.operations.*` defaults |
| `docs` | `openapi.yaml`, `CHANGELOG.md`, `threat-model.md`, `adr/0037-operation-rate-limit.md`, `docs/ia/*` | API 429, threat model, ADR, project status |

## Tasks

### [x] T1 — `OperationRateLimitProperties` (~8 min)

- **Layer:** adapter.in
- **Files:** `src/main/java/com/dawnrock/ddd/adapter/in/OperationRateLimitProperties.java`, `src/test/java/com/dawnrock/ddd/adapter/in/OperationRateLimitPropertiesTests.java`
- **Depends on:** —
- **What to do:**
  1. Record `@ConfigurationProperties(prefix = "app.security.operations")` with `maxPerUser`, `maxPerIp`, `maxTotal`, `window`, modelled on `SignUpLimitProperties` (compact constructor fills defaults and validates: every limit positive, `window` positive, `maxTotal >= maxPerIp` and `>= maxPerUser`). Proposed defaults: `window = 1m`, `maxPerUser = 20`, `maxPerIp = 40`, `maxTotal = 200` (see open questions). Javadoc in Spanish.
- **Acceptance criteria:**
  - [x] Defaults applied when a value is `null`; `IllegalStateException` on a non-positive limit/window and on `maxTotal` below `maxPerIp`/`maxPerUser` (test).

### [x] T2 — `OperationRateLimit` limiter (~12 min)

- **Layer:** adapter.in
- **Files:** `src/main/java/com/dawnrock/ddd/adapter/in/OperationRateLimit.java`, `src/test/java/com/dawnrock/ddd/adapter/in/OperationRateLimitTests.java`
- **Depends on:** T1
- **What to do:**
  1. In-memory sliding-window limiter modelled on `SignUpLimit`, keyed by `LimitKeys.of(ip)` and by username, plus a total deque. One method `register(String ip, String username)` that records the attempt in the IP, user and total windows in a single `synchronized` step and returns `Optional<Duration>` with the longest wait if any cap is already full (checked **before** recording, so a full cap is not grown), else empty. Drop expired entries on read and prune in bulk every N registrations. Take a `Clock`. No reserve/release and no failure tracking: every attempt counts regardless of outcome.
- **Acceptance criteria:**
  - [x] Within the window, the `maxPerUser + 1`-th attempt by one user and the `maxPerIp + 1`-th from one IP return a positive wait; after the window slides they pass again (test).
  - [x] Two IPv6 addresses in the same /64 share the per-IP count; the total cap triggers independently of per-IP/per-user (test).

### [x] T3 — `TooManyOperationsException` + messages (~8 min)

- **Layer:** adapter.in · i18n
- **Files:** `src/main/java/com/dawnrock/ddd/adapter/in/TooManyOperationsException.java`, `src/main/resources/i18n/messages.properties` and every `messages_*.properties`, `src/test/java/com/dawnrock/ddd/adapter/in/TooManyOperationsExceptionTests.java`
- **Depends on:** —
- **What to do:**
  1. `TooManyOperationsException extends RuntimeException implements Translatable`, holding `retryAfter()` and `messageCode()` `error.operation.too-many` (and a `-minutes` variant with the wait as an argument, like the login/sign-up messages). Add the keys in Spanish to `messages.properties` and translate them in every `messages_*.properties`; add the REST `ProblemDetail` title key `problem.too-many-operations.title` / `.detail` alongside the existing too-many titles. Javadoc in Spanish.
- **Acceptance criteria:**
  - [x] `messageCode()`/`messageArguments()` match the new keys (test); every `messages_*.properties` has the new keys (checked by the existing message-parity test, if any, and by `verify`).

### [x] T4 — `OperationRateLimitCheck` + security event + bean wiring (~10 min)

- **Layer:** adapter.in · config
- **Files:** `src/main/java/com/dawnrock/ddd/adapter/in/OperationRateLimitCheck.java`, `src/main/java/com/dawnrock/ddd/adapter/in/SecurityEvent.java`, `config`/support class that builds `SignUpLimit` and `SecurityEvents` (e.g. `SecurityEventsSupport`), `src/test/java/com/dawnrock/ddd/adapter/in/OperationRateLimitCheckTests.java`
- **Depends on:** T2, T3
- **What to do:**
  1. Add the enum constant `SecurityEvent.OPERATION_RATE_LIMITED` (Spanish Javadoc; the name is part of the `event=` log format, ADR 0031). Wrapper (like `SignUpLimitCheck`) with `check(String ip, String username)` that calls `OperationRateLimit.register`; when locked it records `events.record(SecurityEvent.OPERATION_RATE_LIMITED, ip, "rate-limited")` (feeds the alert pipeline) and throws `TooManyOperationsException(wait)`. Build the `OperationRateLimit` and `OperationRateLimitCheck` beans in the same `@Configuration` that builds `SignUpLimit`/`SecurityEvents`, from the properties, the `Clock` and `SecurityEvents`.
- **Acceptance criteria:**
  - [x] When locked, `check` records one `OPERATION_RATE_LIMITED` event and throws `TooManyOperationsException` with the limiter's wait; otherwise it records nothing and returns (test with a fake limiter/clock and a `SecurityEvents` spy/fake).

### [x] T5 — Wire the limit into the REST money endpoints + 429 (~14 min)

- **Layer:** adapter.in.rest
- **Files:** `AccountController.java`, `TransferController.java`, the manual-entry REST controller, `RestExceptionHandler.java`, and their `@WebMvcTest`s
- **Depends on:** T4
- **What to do:**
  1. In each money endpoint (open account `POST /api/accounts`, deposit, withdrawal, transfer, manual entry) call `operationRateLimitCheck.check(ip, username)` before delegating, resolving the IP as the token endpoint does (request/`WebAuthenticationDetails` + `ClientIpResolver`) and the username from the authentication. Do **not** add it to the customer sign-up endpoint (kept under #131). Add `@ExceptionHandler(TooManyOperationsException.class)` to `RestExceptionHandler` returning `tooManyRequests(exception.retryAfter(), problems.of(TOO_MANY_OPERATIONS_TITLE, ...))`.
- **Acceptance criteria:**
  - [x] Over the limit, the endpoint responds `429` with a `Retry-After` header and a `ProblemDetail`, and the use case is never called (`verifyNoInteractions`); under the limit it works as before (`@WebMvcTest`).

### [x] T6 — Wire the limit into the web money controllers (~14 min)

- **Layer:** adapter.in.web
- **Files:** `DepositWebController.java`, `WithdrawalWebController.java`, `TransferWebController.java`, `ManualEntryWebController.java`, `OpenAccountWebController.java`, `AnotherAccountWebController.java`, and their `@WebMvcTest`s
- **Depends on:** T4
- **What to do:**
  1. In each POST (deposit, withdrawal, transfer, manual entry, open account `/accounts/new`, open another account `/accounts/another`), resolve the IP (`HttpServletRequest` + `ClientIpResolver`, as `SignUpController` does) and the username (`Authentication`), call the check, and when it throws return the operation's own view with a global error message (reusing the translated `error.operation.too-many*` key) instead of delegating. Keep the existing `@Valid`/`BindingResult` flow for normal requests. The customer sign-up controller (`SignUpController`) is left on the sign-up limit.
- **Acceptance criteria:**
  - [x] Over the limit, the controller returns the operation's view with the translated message and does not call the use case (`verifyNoInteractions`); under the limit it behaves as before (`@WebMvcTest`).

### [x] T7 — `application.properties` defaults (~5 min)

- **Layer:** build/config
- **Files:** `src/main/resources/application.properties`
- **Depends on:** T1
- **What to do:**
  1. Add the `app.security.operations.*` block (`max-per-user`, `max-per-ip`, `max-total`, `window`) with the proposed defaults, next to the login/sign-up limits, with a Spanish comment referencing #309 and ADR 0037.
- **Acceptance criteria:**
  - [x] The application starts with the block and the limiter reads these values (covered by T5/T6 full-context or a small properties test).

### [x] T8 — OpenAPI 429 on the money endpoints (~10 min)

- **Layer:** docs
- **Files:** `docs/api/openapi.yaml`, `docs/api/CHANGELOG.md`
- **Depends on:** T5
- **What to do:**
  1. Add the `429 Too Many Requests` response (with the `Retry-After` header and the shared `ProblemDetail` schema) to the open-account, deposit, withdrawal, transfer and manual-entry operations, reusing the existing too-many response shape if one exists. Bump `info.version` (minor: only adds a response; confirm with `oasdiff` that it is not breaking), add a `CHANGELOG.md` entry, and run `npx @redocly/cli lint docs/api/openapi.yaml` and `node scripts/contract-test.mjs`.
- **Acceptance criteria:**
  - [x] `redocly lint` has no errors; `info.version` bumped per ADR 0014 with its CHANGELOG entry; `scripts/check-contract-version.mjs` passes in CI.

### [x] T9 — Threat model + ADR 0037 (~10 min)

- **Layer:** docs
- **Files:** `docs/arquitectura/threat-model.md`, `docs/adr/0037-operation-rate-limit.md`
- **Depends on:** T5, T6
- **What to do:**
  1. Update W20: move its "no per-operation rate limit … accepted residual" to covered (or add a dedicated row for operation flooding, D/W13-style), listing the new limit and that rejections are recorded as `OPERATION_RATE_LIMITED` and alerted (ADR 0031); update "Last reviewed". Write ADR 0037 "Operation rate limit" in the line of ADR 0017/0018 (in-memory, per IP + per user + total, single instance, security event + alert, accepted residuals).
- **Acceptance criteria:**
  - [x] The threat model reflects the new control and ADR 0037 records the decision and its accepted residuals.

### [x] T10 — Project status (~5 min)

- **Layer:** docs
- **Files:** `docs/ia/estado-del-proyecto.md`, `docs/ia/decisiones.md`, `docs/ia/pendientes.md`, `docs/ia/historial.md`
- **Depends on:** T1–T9
- **What to do:**
  1. `estado-del-proyecto.md`: #309 in Done with its PR and the next-step sentence; update "Last updated". `decisiones.md`: the operation-limit decision (ADR 0037). `pendientes.md`: close the "Web amount DoS" per-operation-limit residual and note the remaining accepted in-memory/single-instance stance; its accepted residuals. `historial.md`: a row for the PR/#309.
- **Acceptance criteria:**
  - [x] The four files are updated; the CI check on a `Closes #309` PR touching `estado-del-proyecto.md` passes.

### [x] T11 — Review corrections (revisor-ddd)

- **Layer:** adapter.in (rest + web), docs, build
- **Files:** `CurrencyQuoteController`, `CurrencyQuoteWebController`, their tests, `AccountControllerTests`, `scripts/contract-test.mjs`, `docs/api/openapi.yaml`, `docs/api/CHANGELOG.md`, `docs/adr/0037-operation-rate-limit.md`, `docs/arquitectura/threat-model.md`, `docs/ia/decisiones.md`, `OperationRateLimit` (Javadoc)
- **What to do:**
  1. The `revisor-ddd` review found that the foreign-currency deposit (`converted-deposits`, the redemption of a quote) moves money but was not limited: wire the guard in the REST `deposit` and the web `accept`, with their 429/message tests; add the 429 to `converted-deposits` in OpenAPI and extend the CHANGELOG, the ADR scope and threat W21.
  2. Raise `app.security.operations.*` in `scripts/contract-test.mjs` so Schemathesis is not throttled (the ADR and `decisiones.md` already claim it does).
  3. Add the missing 429 tests for the REST account opening and withdrawal (the limit lines had no test).
  4. Fix the "request-scoped" wording of `OperationRateLimitGuard` (a singleton with a request-scoped `HttpServletRequest` proxy) and clarify `OperationRateLimit`'s Javadoc on what reaches it (a REST request rejected by `@Valid` is not counted; a web one is).
- **Acceptance criteria:**
  - [x] The foreign-currency deposit is limited on both adapters, with tests; the account opening and the withdrawal have a 429 test; `./mvnw verify` green; OpenAPI valid and version correct.

## Global acceptance criteria

**Specific:**

- [ ] Over the configured per-IP or per-user limit within the window, a money operation is rejected with `429` + `Retry-After` (REST) or the operation's page with the translated message (web), without calling the use case.
- [ ] Under the limit, every money operation behaves exactly as before.
- [ ] Limits are configurable via `app.security.operations.*`, with the IP counted per IPv6 /64 (`LimitKeys`).

**Fixed:**

- [ ] All tasks and their criteria are checked.
- [ ] `./mvnw verify` ends in `BUILD SUCCESS` (JUnit + ArchUnit + static analysis).
- [ ] `./mvnw spring-boot:run` starts and `GET /actuator/health` returns `{"status":"UP"}`.
- [ ] The phase architecture is respected (hexagonal: dependencies point to the hexagon; the limit stays in `adapter.in`), verified by ArchUnit.
- [ ] The domain only depends on the JDK (rule D1; ADR 0009 and 0026), verified by ArchUnit.
- [ ] New tests follow `src/test/CLAUDE.md` (method name in English camelCase + `@DisplayName` in Spanish).
- [ ] No dependencies added beyond the planned ones.
- [ ] API changes: `docs/api/openapi.yaml` reflects the 429 with `info.version` bumped per ADR 0014 and a `docs/api/CHANGELOG.md` entry, `npx @redocly/cli lint docs/api/openapi.yaml` has no errors and `node scripts/contract-test.mjs` passes.
- [ ] Every new user-facing text has its key in `i18n/messages.properties` and in every `messages_*.properties` (ADR 0029).
- [ ] Public and protected production code has its Javadoc in Spanish (ADR 0036; Checkstyle).
- [ ] Security: `docs/arquitectura/threat-model.md` updated (ADR 0030) and ADR 0037 added.
- [ ] Any new business term is in `docs/dominio/glosario.md` (none expected: "operation rate limit" is infrastructure, not ubiquitous language).
- [ ] Documentation written or changed by this plan is in English.
- [ ] Project status updated: `estado-del-proyecto.md`, `decisiones.md`, `pendientes.md`, `historial.md`.

## Risks and open questions

- **Default limits (T1/T7).** Proposed `window = 1m`, `maxPerUser = 20`, `maxPerIp = 40`, `maxTotal = 200`: generous for a real user, tight enough to blunt a burst. To confirm with the user; easy to tune later via properties. A too-low value would annoy the demo (the CLI `demo` profile runs several operations at start, but as `system`/admin through the CLI adapter, which is not rate-limited).
- **Where to insert the check.** Explicit call per controller (consistent with `SignUpLimitCheck`) vs. a shared `HandlerInterceptor` for the money POST paths. The plan uses explicit calls: easier to unit-test per `@WebMvcTest` and to resolve IP/username with the data each controller already has. An interceptor could be a later refactor.
- **Account opening with a deposit (decided: in scope).** Covered by T5/T6 for `OpenAccountWebController` (`/accounts/new`), `AnotherAccountWebController` (`/accounts/another`) and the REST open endpoint (`POST /api/accounts`). The customer self sign-up endpoint stays on the sign-up limit (#131) to avoid double-limiting.
- **Security events / alerts (decided: in scope).** The check records each rejection as `SecurityEvent.OPERATION_RATE_LIMITED` through `SecurityEvents` (ADR 0031); when it passes its threshold within the window, one alert goes out through the `SecurityAlerts` port (Telegram), like the login/sign-up limits. Covered by T4; T9 notes it in the threat model and ADR 0037.
- **Counters in memory, single instance.** Same accepted stance as W13/D3: reset on restart, not shared; a NAT or shared /64 shares the per-IP quota. Recorded as an accepted residual in ADR 0037.
