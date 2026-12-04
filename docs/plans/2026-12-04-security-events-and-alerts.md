# Plan: Security events and alerts (OWASP A09)

- **Issue:** [#232](https://github.com/dawnrock/Proyect-DDD-Claude/issues/232)
- **Type:** feature
- **Phase:** 2 · Hexagonal architecture
- **Base branch:** `Hexagonal`
- **Date:** 2026-12-02 (rechecked 2026-12-04)
- **Status:** in progress
- **Total estimate:** ~105 min (12 tasks)

## Goal

Security failures (lockouts, rejected sign-ups, failed Auth0 sign-ins and linkings, rejected API calls, forbidden operations) leave scattered log lines or none, and nobody is told when they pile up. This plan writes each one to the `security` logger with one common format and no personal data, and sends a Telegram message when one type of event repeats within a window set in `application.properties`.

### Out of scope

- Successful events (sign-ins, linkings, administrator actions), an audit table and a screen to look at events. The threat model of #231 (W10, P7) also names these: what this issue does not cover stays open there.
- Rejections while a login lock is already active: the event is the start of the lock.
- A request to the API **without** a token (401 `auth.unauthenticated`): it carries no credential and any crawler causes it. The issue lists "invalid token or without permission".
- 403s of the **web** security chain (role rule on a URL, CSRF). The issue lists the API's and `ForbiddenOperationException`.
- Auth0 unreachable (503): an availability problem, not a security event.
- Other channels, several instances, persistent counters.
- The Telegram setup of Claude Code and CI (`scripts/notify.mjs`, hooks, `ci.yml`): not touched.

## Context

Decisions of the user (2026-12-02): alerts through **Telegram, sent by the application**; the origin is logged as a **pseudonym with a key per start**; the default threshold is **10 events of one type in 10 minutes**. Decision of the user (2026-12-04): the application **reuses the bot and chat of CI and Claude Code**; `APP_ALERTS_TELEGRAM_BOT_TOKEN` and `APP_ALERTS_TELEGRAM_CHAT_ID` in Render take the same values as the `TELEGRAM_*` secrets.

| Layer / package | File | Change |
| --------------- | ---- | ------ |
| `application` | `SecurityAlerts.java` (new) | Output port: `void alert(String eventType, int count, Duration window)`. Plain types, because output adapters may only know `application` through interfaces |
| `adapter.out.telegram` | `TelegramSecurityAlerts.java`, `TelegramProperties.java` (new) | Implements the port with the JDK's `HttpClient.sendAsync` |
| `adapter.in` (root) | `SecurityEvent.java`, `SecurityEvents.java`, `SecurityAlertsProperties.java`, `OriginPseudonym.java` (new); `SecuritySupport.java` | Event types, the only writer to the `security` logger, window counter, beans |
| `adapter.in` (root) | `LoginAttempts.java`, `ThrottledAuthenticationProvider.java`, `SignUpLimit.java`, `CustomerRegistration.java`, `ExternalIdentityLinking.java` | Emit events |
| `adapter.in.web` | `OAuth2LoginFailureHandler.java`, `WebSecurityConfig.java`, `SignUpController.java`, `WebExceptionHandler.java` | Emit events |
| `adapter.in.rest` | `ApiErrorResponses.java`, `ApiSecurityConfig.java`, `RestExceptionHandler.java` | Emit events |
| resources | `application.properties` | `app.security.alerts.*` |
| tests | `HexagonalArchitectureTests.java` | New adapter `telegram` in the onion |
| docs | ADR 0031, ADR 0017/0018, `docs/deploy/render.md`, `fase-2-hexagonal.md`, `docs/ia/*` | See T12 |

**Format.** One line per event, `WARN`, logger `security`, stable keys in English (it is a format for tools):

```
event=LOGIN_LOCKED origin=3f9a1c07b2de reason=too-many-failures
```

| `event` | Emitted by | `reason` |
| ------- | ---------- | -------- |
| `LOGIN_LOCKED` | `ThrottledAuthenticationProvider`, when a failure starts the lock | `too-many-failures` |
| `SIGN_UP_REJECTED` | `CustomerRegistration` (`tryReserve` rejects) and `SignUpController` (step 1) | `limit-reached` |
| `SIGN_UP_PROBING_LOCKED` | `CustomerRegistration`, when a failure fills the probing window | `too-many-failures` |
| `AUTH0_LOGIN_FAILED` | `OAuth2LoginFailureHandler` (not for an unlinked identity) | OAuth2 code, or exception type |
| `IDENTITY_LINK_FAILED` | `ExternalIdentityLinking` | `bad-credentials`, `account-unusable`, `already-linked` |
| `API_TOKEN_REJECTED` | `ApiErrorResponses.commence` | `invalid-token`, `unlinked-identity` |
| `API_ACCESS_DENIED` | `ApiErrorResponses.handle` | message code of the operation |
| `OPERATION_FORBIDDEN` | `RestExceptionHandler`, `WebExceptionHandler` | `messageCode()` of `ForbiddenOperationException` only |

**Decisions.**

- **No personal data.** Never the user name, e-mail, document, IBAN, Auth0 `sub`, exception message, URL or token. `reason` is a constant or a code, and `SecurityEvents` replaces anything outside `[A-Za-z0-9._-]` and cuts it at 64 characters, because an OAuth2 error code can come from the request (log injection). `origin` is the first 12 hexadecimal digits of an HMAC-SHA256 of `LimitKeys.of(ip)` with a random 32-byte key per start: it groups events of one origin until the next restart and cannot be reversed by trying every IPv4 without the key. The current warnings of `ThrottledAuthenticationProvider` and `OAuth2LoginFailureHandler` are **replaced**, not duplicated.
- **Once per event.** `API_ACCESS_DENIED` (chain) and `OPERATION_FORBIDDEN` (MVC) cannot both occur: the chain rejects first. For the lock, `LoginAttempts` must say whether *this* failure started it: today `lockedFor` after a failure is true for every request of a simultaneous burst, so it would log several times.
- **Alert.** `SecurityEvents` keeps the last `threshold` instants per type (bounded memory: a fixed set of types). When the window holds `threshold` events it calls the port **once** and silences that type for one window. Uses the core's `Clock`. "Exceeding" means reaching it: the 10th event alerts, the 9th does not.
- **Where the port lives.** `application`, like `CustomerOwnershipRepository`, because `HexagonalArchitectureTests` only lets output adapters implement ports of the hexagon. The support in the root of `adapter.in` calls it: security events are a concern of the entry side and no use case is involved. A use case that only forwards was discarded.
- **Telegram.** No dependency: JDK `HttpClient`, 5 s timeout, asynchronous, so a slow Telegram never delays a login and a failure never reaches the caller. The bot token is part of the URL, so a failure logs only the status or the exception type, **never the URL or the message**. Neither variable set → no-op, as in the tests and locally; only one, or a malformed token → the start fails, as with Auth0. The text holds the type, count and window, with no origin.
- **Wiring.** `SecuritySupport` creates the beans; every `@WebMvcTest` imports it, so the port arrives as `ObjectProvider<SecurityAlerts>`, and the clock as today.

Properties: `app.security.alerts.threshold=10`, `app.security.alerts.window=10m`, `app.security.alerts.telegram.bot-token=${APP_ALERTS_TELEGRAM_BOT_TOKEN:}`, `app.security.alerts.telegram.chat-id=${APP_ALERTS_TELEGRAM_CHAT_ID:}`.

## Tasks

### [x] T1 — Output port and Telegram properties (~5 min)

- **Layer:** application · adapter.out
- **Files:** `application/SecurityAlerts.java`, `adapter/out/telegram/TelegramProperties.java`, its test
- **Depends on:** —
- **What to do:**
  1. Create the port, with Javadoc saying that it must not block nor throw.
  2. `record` with `botToken` and `chatId`: both blank → not configured; only one, or a token outside `\d+:[A-Za-z0-9_-]+` → `IllegalStateException` in Spanish that does not include the value.
- **Acceptance criteria:**
  - [x] `TelegramPropertiesTests`: none, both, only one, malformed token; the message does not contain the token.

### [x] T2 — Telegram adapter and its architecture rule (~10 min)

- **Layer:** adapter.out · tests
- **Files:** `adapter/out/telegram/TelegramSecurityAlerts.java`, its test, `HexagonalArchitectureTests.java`
- **Depends on:** T1
- **What to do:**
  1. Package-private component with `sendAsync`; a package-private constructor takes the base URI. The test uses the JDK's `com.sun.net.httpserver.HttpServer` on a local port.
  2. Add `.adapter("telegram", "..adapter.out.telegram..")` to the onion and validate the rule by breaking it (temporary dependency on `adapter.out.event`).
- **Acceptance criteria:**
  - [x] `TelegramSecurityAlertsTests`: sends chat id and text to `/bot<token>/sendMessage`; a 500 and a refused connection neither throw nor write the token to the log; not configured → no request.
  - [x] The broken rule fails and, once reverted, `HexagonalArchitectureTests` passes (noted in the commit).

### [x] T3 — Common format without personal data (~10 min)

- **Layer:** adapter.in
- **Files:** `adapter/in/SecurityEvent.java`, `OriginPseudonym.java`, `SecurityEvents.java`, `SecurityEventsTests.java`
- **Depends on:** —
- **What to do:**
  1. Enum with the eight types; pseudonym over `LimitKeys`; `SecurityEvents.record(type, ip, reason)` writes one `WARN` line to the logger `security`.
- **Acceptance criteria:**
  - [x] The line has the exact format, exactly once, without the IP; the same IP (or /64) gives the same origin, another IP another one, and another start (key) another one.
  - [x] A reason with line breaks or longer than 64 characters is cleaned.

### [x] T4 — Threshold and window (~10 min)

- **Layer:** adapter.in
- **Files:** `adapter/in/SecurityAlertsProperties.java`, `SecurityEvents.java`, `SecurityEventsTests.java`, `application.properties`
- **Depends on:** T1, T3
- **What to do:**
  1. Properties record with defaults 10 and 10m, validated like `LoginAttemptsProperties`.
  2. Counter per type, one alert per window, with `MutableClock`. An exception of the port never reaches the caller.
- **Acceptance criteria:**
  - [x] The 9th event does not alert and the 10th does, once; events older than the window do not count; types count apart; after one window it can alert again.
  - [x] Non-positive threshold or window fails with `IllegalStateException`; a port that throws does not break `record`.

### [x] T5 — Beans in `SecuritySupport` (~5 min)

- **Layer:** adapter.in
- **Files:** `SecuritySupport.java`, its existing web tests
- **Depends on:** T2, T4
- **What to do:**
  1. Beans for `OriginPseudonym` and `SecurityEvents`, with `ObjectProvider<SecurityAlerts>` and `ObjectProvider<Clock>`. Enable both property records.
- **Acceptance criteria:**
  - [x] `./mvnw verify` green: every `@WebMvcTest` starts without the port.
  - [x] `DddLabApplicationTests`: the context starts with no Telegram variables, and the adapter is not configured.

### [x] T6 — `LOGIN_LOCKED`, once per lock (~10 min)

- **Layer:** adapter.in
- **Files:** `LoginAttempts.java`, `ThrottledAuthenticationProvider.java`, their tests (and the constructor calls in `CaseInsensitiveLoginTests`, `CustomerRegistrationExternalIdentityTests`, `ExternalIdentityLinkingTests`)
- **Depends on:** T5
- **What to do:**
  1. `LoginAttempts` answers whether a failure is the one that started the lock (only the first of a burst); pruned with the rest of its state.
  2. Replace `log.warn` and `forLog` with the event.
- **Acceptance criteria:**
  - [x] The failure that reaches the limit leaves one event, later rejections none, and a simultaneous burst exactly one.
  - [x] A new lock after the previous one expires leaves another event; the log contains neither the user nor the IP.

### [x] T7 — `SIGN_UP_REJECTED` and `SIGN_UP_PROBING_LOCKED` (~10 min)

- **Layer:** adapter.in
- **Files:** `SignUpLimit.java` (`recordFailure` answers whether it just filled the window), `CustomerRegistration.java`, `web/SignUpController.java`, their tests
- **Depends on:** T5
- **What to do:**
  1. Emit at the rejection in `reserveAndOpen`, at the probing lock and at the step 1 check.
- **Acceptance criteria:**
  - [x] Each rejected attempt leaves one event and a sign-up that fails for another reason none.
  - [x] The 10th revealing failure leaves one `SIGN_UP_PROBING_LOCKED`; no document, user name, e-mail or IP in the log.

### [x] T8 — `AUTH0_LOGIN_FAILED` and `IDENTITY_LINK_FAILED` (~10 min)

- **Layer:** adapter.in
- **Files:** `web/OAuth2LoginFailureHandler.java`, `web/WebSecurityConfig.java`, `ExternalIdentityLinking.java`, their tests
- **Depends on:** T5
- **What to do:**
  1. The handler takes `SecurityEvents` and `ClientIpResolver` and replaces its `log.warn`; an unlinked identity emits nothing.
  2. `ExternalIdentityLinking.link` emits and rethrows. `TooManyLoginAttemptsException` and an expired identity emit nothing (the first is `LOGIN_LOCKED`).
- **Acceptance criteria:**
  - [x] `OAuth2LoginFailureHandlerTests`: one event with the code, without e-mail, `sub` or message; unlinked leaves none. `WebSecurityConfigOAuth2Tests` adapted.
  - [x] `ExternalIdentityLinkingTests`: one event with its reason for wrong password, disabled account and already linked.

### [x] T9 — `API_TOKEN_REJECTED` and `API_ACCESS_DENIED` (~10 min)

- **Layer:** adapter.in
- **Files:** `rest/ApiErrorResponses.java`, `rest/ApiSecurityConfig.java`, `ApiSecurityTests`, `ApiAuth0TokensTests`, `ApiAuth0UnavailableTests`
- **Depends on:** T5
- **What to do:**
  1. Emit after choosing the answer; status, headers and body do not change.
- **Acceptance criteria:**
  - [x] Invalid token, unlinked identity and missing role leave one event each, without the token or the URL; no token and 503 leave none.
  - [x] The existing assertions on the answers pass unchanged.

### [x] T10 — `OPERATION_FORBIDDEN` (~5 min)

- **Layer:** adapter.in
- **Files:** `rest/RestExceptionHandler.java`, `web/WebExceptionHandler.java`, their tests
- **Depends on:** T5
- **What to do:**
  1. Emit only for `ForbiddenOperationException`, not for the other `OperationNotAllowedException` (`NotACustomerException`).
- **Acceptance criteria:**
  - [x] One event with the message code for `ForbiddenOperationException` in the API and in the web, none for `NotACustomerException`; answers unchanged.

### [x] T11 — End-to-end check (~10 min)

- **Layer:** tests
- **Files:** `src/test/java/com/dawnrock/ddd/SecurityEventsFlowTests.java` (full context, `SecurityAlerts` simulated with Mockito: it is a port)
- **Depends on:** T6, T9
- **What to do:**
  1. Ten invalid-token requests through the real chain: ten events and one alert, with the JSON answers intact.
  2. A default context (no variables) makes no outgoing call.
- **Acceptance criteria:**
  - [x] The port is called once, on the 10th request and not on the 9th. The default context without variables is covered by `DddLabApplicationTests` and `TelegramSecurityAlertsTests` (an unconfigured adapter sends nothing).

### [x] T12 — Documentation and status (~10 min)

- **Layer:** docs
- **Files:** `docs/adr/0031-security-events.md`, `docs/adr/README.md`, ADR 0017 and 0018 (lock warnings amended), `docs/arquitectura/fase-2-hexagonal.md` (new adapter and port), `docs/deploy/render.md` (two variables, how to read `security`, the replaced `Falló el retorno de Auth0` line), `docs/arquitectura/threat-model.md` (W10, P7), `docs/ia/{estado-del-proyecto,decisiones,pendientes,historial}.md`
- **Depends on:** T11
- **What to do:**
  1. ADR 0031: format, no personal data, Telegram and its discarded alternatives. Use the next free number if 0030 or 0031 is taken when it is written.
  2. `pendientes.md`: owner step (create the variables in Render, check a real alert), counters lost on restart.
- **Acceptance criteria:**
  - [x] ADR indexed, no document still quotes the removed log lines (only as "the former line" in ADR 0031 and `render.md`), and CI's status check passes (`estado-del-proyecto.md` updated).

### [x] T13 — Review fixes (~5 min)

- **Layer:** adapter.in, adapter.out
- **Files:** `adapter/out/telegram/TelegramProperties.java`, `adapter/in/SecurityAlertsProperties.java`, their tests, ADR 0031
- **Depends on:** T12
- **What to do:** fix the `revisor-ddd` findings: the record's `toString()` showed the bot token; cap the threshold at 1000; note in ADR 0031 the conscious port exception and the scope of "one writer".
- **Acceptance criteria:**
  - [x] `toString()` never shows the token; a threshold above 1000 fails the start (red first, then green).

## Global acceptance criteria

**Specific:**

- [ ] The eight event types leave exactly one line in the `security` logger, with the common format and no user, IP, e-mail, document, IBAN, `sub`, URL or token.
- [ ] The alert is sent at the threshold and not before (controlled clock), and never in the tests' local mode.
- [ ] A slow or failing Telegram changes no answer, and the bot token never reaches the log.

**Fixed:**

- [ ] All tasks and their criteria are checked.
- [ ] `./mvnw verify` ends in `BUILD SUCCESS` (JUnit + ArchUnit).
- [ ] `./mvnw spring-boot:run` starts and `GET /actuator/health` returns `{"status":"UP"}`.
- [ ] The phase architecture is respected (hexagonal: dependencies point to the hexagon), verified by ArchUnit.
- [ ] The domain only depends on the JDK (rule D1, which also rejects Lombok; ADR 0009 and 0026), verified by ArchUnit.
- [ ] New tests follow `src/test/CLAUDE.md` (method name in English camelCase + `@DisplayName` in Spanish).
- [ ] No dependencies added beyond the planned ones (or justified in an ADR): none added; the integration has ADR 0031.
- [ ] If the API changes: n/a (statuses, bodies and headers do not change).
- [ ] Any new business term is in `docs/dominio/glosario.md`: n/a (technical terms only).
- [ ] Documentation written or changed by this plan is in English.
- [ ] Project status updated: issue status and next step in `docs/ia/estado-del-proyecto.md` (kept short), new decisions in `decisiones.md`, pending items in `pendientes.md` and a row in `historial.md`.

## Risks and open questions

- **Order:** #231 is done ([PR #241](https://github.com/dawnrock/Proyect-DDD-Claude/pull/241), merged): ADR 0030 is taken and the threat model lists W10 and P7 as open with a link here, so T12 closes them. Rechecked against `Hexagonal` at `110057c0` (2026-12-04): every file and seam this plan names still exists. This plan replaces `2026-12-02-pinned-ci-actions.md` in `docs/plans/` (limit of five).
- **The pseudonym is not anonymous data** while the process lives (GDPR pseudonymisation): it can no longer be matched after a restart, because the key is never stored. It also no longer tells which IP to block; blocking by hand needs Cloudflare's or Render's own logs.
- **Noise:** an API client with an expired token in a retry loop reaches 10 in 10 minutes; silence limits it to one message per window, and the threshold is configurable.
- **Slow attacks** below 10 per window raise no alert, and restarts (Render sleeps the free instance) reset the counters.
- **PMD `CouplingBetweenObjects`** and constructor sizes (`SignUpController`, `CustomerRegistration`) may complain about one more collaborator; fix by design, not with a suppression. Adding `SecurityEvents` changes constructors in about ten test sites.
- **One bot for three systems (accepted by the user):** the same token lives in GitHub secrets, `.claude/settings.local.json` and Render. A leak from any of them means revoking it and updating all three; ADR 0031 records it as an accepted trade-off and `docs/deploy/render.md` says where else the token must be replaced. Security alerts and CI failures arrive in the same chat, so the alert text starts with a clear prefix (for example `🚨 Seguridad`).


## Deviations

- **Extra classes to keep PMD's `CouplingBetweenObjects` (threshold 20) under its limit, by design and without suppressions:** `SecurityEventsSupport` (the event beans, imported by `SecuritySupport`), `SignUpLimitCheck` (the step-1 limit check and its event for `SignUpController`), `ForbiddenOperationEvents` (shared by both error handlers; it takes Spring's `WebRequest`), and in the tests `RecordingSecurityEvents`, `CustomerRegistrationSecurityEventsTests`, `ApiErrorResponsesTests` and `ForbiddenOperationEventsTests`.
- **`OAuth2LoginFailureHandler` and `ApiErrorResponses` are now beans** imported by their security configurations (`@Import`), instead of being built inside them.
- **`SIGN_UP_REJECTED` on the web's step 1 is recorded only on the POST;** the GETs still show the notice without recording an event, so reloading the page does not count as an attempt.
- **The worktree of the plan (`feature-plan-232-…`) was reused** with the branch renamed to `feat/security-events-and-alerts` and recreated from `origin/Hexagonal`.
- **T11:** the default context without variables is checked by `DddLabApplicationTests` and `TelegramSecurityAlertsTests`, not by a second test in `SecurityEventsFlowTests`. The test passed at once (characterization) and was validated by temporarily removing the `API_TOKEN_REJECTED` event (red: "Wanted but not invoked").
