# Plan: Own answer for unexpected errors (500), on the web and in the API

- **Issue:** [#282](https://github.com/dawnrock/Proyect-DDD-Claude/issues/282)
- **Type:** fix
- **Phase:** 2 · Hexagonal architecture
- **Base branch:** `Hexagonal`
- **Date:** 2026-12-28
- **Status:** in progress
- **Total estimate:** ~85 min (9 tasks)

## Goal

**Now:** when something fails unexpectedly, the framework answers. The web shows Spring Boot's «Whitelabel Error Page», in English and without the bank's layout; the API answers Spring's JSON (`timestamp`, `status`, `error`, `path`). **Expected:** the web shows a translated `error/500` page and the API a translated `ProblemDetail` with a stable `code`; neither says anything about the exception, which goes whole to the log. It closes the open threats W18 and P13 (OWASP A10:2025).

### Out of scope

- The API errors other than the 500 that Spring answers by itself: a 404 of an unknown path and a 405 get its JSON. The 400 of a malformed request does change (T6).
- `docs/ia/pendientes.md`, review of #150: turning `DataIntegrityViolationException` and `OptimisticLockingFailureException` into 4xx errors. They stay 500, now with our answer.
- Alerts for 500s (Telegram, `security` logger): an unexpected failure is not a security event (ADR 0031).
- `Monolithic`: frozen.

## Context

Tried on 2026-12-28 in a throwaway copy, with the application on a real port and `CheckingAccountQueries` throwing:

- **Web: the template is enough.** Spring Boot's error controller looks for `error/<status>`, as it already does for the 404 of an unknown path. It covers failures in controllers, filters and templates, follows `Accept-Language`, keeps the CSP and works with htmx (`app.js` paints any HTML error page). Tomcat already logs the exception. A `@WebMvcTest` does **not** resolve that view, so its test needs a real port.
- **API: a filter, not an `@ExceptionHandler(Exception.class)`.** The handler would have two holes:
  - It only sees controllers. In production every request reads the user from the database while it checks the Auth0 token (`Auth0AccessTokens`), inside the security chain: with the database down, the most likely 500 never reaches a controller.
  - It would compete with `ExchangeRateRestExceptionHandler`: neither advice has an order, so a catch-all could turn its 503 into a 500.

  A filter at the start of the `/api/**` chain covers both, keeps the security headers (checked) and does not touch the errors already translated, because they never reach it as exceptions.
- **A third way to a 500:** `ResponseEntityExceptionHandler` answers some 500s itself (a response that cannot be written as JSON), in English and without `code`. They never reach the filter: T4.
- **DevTools** (local only, not in the jar) turns on `spring.web.error.include-message` and `include-stacktrace` for whatever `/error` still answers: T5.

| Layer / package | File | Change |
| --------------- | ---- | ------ |
| `adapter.in.web` | `src/main/resources/templates/error/500.html`, `4xx.html` | New pages, like `error/404` |
| `adapter.in.rest` | `ApiUnexpectedErrorFilter.java` | New filter: logs the exception and writes the 500 |
| `adapter.in.rest` | `ApiSecurityConfig.java` | The filter, first in the API chain |
| `adapter.in.rest` | `RestExceptionHandler.java` | Spring's own 500s, with our title, detail and `code` |
| resources | `i18n/messages*.properties` (four files) | `error-page.500.*`, `error-page.4xx.*`, `problem.unexpected.*` |
| resources | `application.properties` | `spring.web.error.include-*=never` |
| `docs` | `openapi.yaml`, `CHANGELOG.md`, `threat-model.md`, `docs/ia/` | 500 in the contract (2.10.0), W18 and P13 covered |

No domain, application or `adapter.out` change; no new dependency. The new code is `server.unexpected` (fixed codes of the API: `request.*`, `media-type.*`, `auth.*`).

## Tasks

### [x] T1 — Web pages for the 500 and the other 4xx (~15 min)

- **Layer:** adapter.in (web)
- **Files:** `templates/error/500.html`, `templates/error/4xx.html`, `i18n/messages*.properties`, `static/js/app.js` (comment), `src/test/java/com/dawnrock/ddd/UnexpectedErrorsTests.java`
- **Depends on:** —
- **What to do:**
  1. Red: `UnexpectedErrorsTests` (`@SpringBootTest` on a random port, `demo` profile, `CheckingAccountQueries` mocked to throw an `IllegalStateException` with a recognisable message). Sign in as `ada` and ask for `/`: 500 with our page, in Spanish and with `Accept-Language: en`.
  2. `error/500.html` copied from `error/404.html`, with the Lucide icon `server-crash`, and `error-page.500.title` and `error-page.500.detail` in the four languages. The text says that something failed on our side, not the user's, and to check the account's movements before repeating an operation.
  3. `error/4xx.html`, which Spring Boot uses for any 4xx without its own page: the status in the label, `error-page.4xx.title` and `error-page.4xx.detail`. Red with `/accounts/not-a-uuid`.
  4. The comment of `app.js` that lists our own error pages names them too.
- **Acceptance criteria:**
  - [x] The page has the bank's layout and follows the language of the request.
  - [x] It contains neither the exception's message nor «Whitelabel».
  - [x] A 400 gets the generic page, and the 403 and the 404 keep theirs.

### [x] T2 — Filter that answers the API's unexpected errors (~10 min)

- **Layer:** adapter.in (rest)
- **Files:** `ApiUnexpectedErrorFilter.java`, `ApiUnexpectedErrorFilterTests.java`, `i18n/messages*.properties`
- **Depends on:** —
- **What to do:**
  1. Package-private `OncePerRequestFilter` that catches `ServletException` and `RuntimeException`, logs them with `log.error` and writes the 500 with `ApiErrorResponses.writeProblem`, in the language of the `LocaleResolver`: `problem.unexpected.title`, `problem.unexpected.detail`, `server.unexpected`.
  2. If the response is already committed, it rethrows: nothing can be rewritten. `resetBuffer()` and not `reset()`, which would drop the security headers. An `IOException` goes through: it is the client that left.
- **Acceptance criteria:**
  - [x] A chain that throws gives a 500 `application/problem+json` in Spanish and in English, without the exception's message.
  - [x] With the response committed, the exception goes on; an `IOException` too.
  - [x] The log has the exception with its stack trace (`OutputCaptureExtension`).

### [x] T3 — The filter in the API's security chain (~10 min)

- **Layer:** adapter.in (rest)
- **Files:** `ApiSecurityConfig.java`, `ApiUnexpectedErrorsTests.java`, `UnexpectedErrorsTests.java`
- **Depends on:** T1, T2
- **What to do:**
  1. Red: with the port mocked to throw, `GET /api/accounts` gives our 500; and the same when what fails is the token decoder (not a `JwtException`), that is, inside the security chain.
  2. Add the filter before the first one of the chain (`DisableEncodeUrlFilter`), so it wraps the rest.
  3. One case on the real port, in `UnexpectedErrorsTests`.
- **Acceptance criteria:**
  - [x] Both failures give the `ProblemDetail`, and the response keeps the CSP and `X-Content-Type-Options`.
  - [x] The existing tests of the 400, 401, 403, 404, 415, 422, 429 and 503 pass unchanged.

### [x] T4 — The 500s Spring resolves by itself (~5 min)

- **Layer:** adapter.in (rest)
- **Files:** `RestExceptionHandler.java`, `RestExceptionHandlerTests.java`, `support/FailingTestController.java`
- **Depends on:** T2
- **What to do:**
  1. Red: a test endpoint that returns something Jackson cannot write.
  2. In `handleExceptionInternal`, a 500 is logged with `log.error` and gets the title, detail and `code` of T2. If PMD complains about coupling, the logic goes to `ApiProblems`, never to an exclusion.
- **Acceptance criteria:**
  - [x] That endpoint answers our `ProblemDetail`, and the 400s keep `request.malformed`.

### [x] T5 — Same answer with DevTools (~5 min)

- **Layer:** config
- **Files:** `application.properties`
- **Depends on:** —
- **What to do:**
  1. `spring.web.error.include-message`, `include-stacktrace` and `include-binding-errors` to `never`, with a comment: DevTools turns them on. The console still shows everything.
- **Acceptance criteria:**
  - [x] With `./mvnw spring-boot:run`, `curl localhost:8080/error` no longer carries `message` (it does today).

### [x] T6 — A malformed request to the API is a 400 of ours (~10 min)

Added on 2026-12-28 while running the contract tests of T7, with the user's "yes". Two findings:

- **Already in `Hexagonal`:** Spring Security's firewall rejects a path such as `/api/accounts/%C2%8A%25/deposits` before the filter chain, and the 400 carries Spring's JSON. The contract promises a `ProblemDetail` (Schemathesis ST105; the CI does not generate that case).
- **Regression of T3:** a query that cannot be decoded (`?x=%FF`) makes Tomcat throw `InvalidParameterException`, which it turned into a 400. The new filter answered 500 and logged an error.

- **Layer:** adapter.in (rest)
- **Files:** `ApiMalformedRequests.java`, `ApiUnexpectedErrorFilter.java`, `ApiErrorResponses.java`, `ApiSecurityConfig.java`, `i18n/messages*.properties` and their tests
- **Depends on:** T3
- **What to do:**
  1. `ApiMalformedRequests`: the `RequestRejectedHandler` of the firewall. For `/api/**` it writes a 400 `ProblemDetail` with `request.malformed`; for the web, what Spring Security did (the `error/4xx` page).
  2. The filter lets the firewall's exception go on (it reaches that handler) and answers the same 400 to an `InvalidParameterException`. Neither is logged as an error.
- **Acceptance criteria:**
  - [x] Both requests give a 400 `ProblemDetail`, translated, and nothing in the error log.
  - [x] The same path on the web gives the generic page of T1.

### [x] T7 — The 500 in the contract (~10 min)

- **Layer:** docs
- **Files:** `docs/api/openapi.yaml`, `docs/api/CHANGELOG.md`
- **Depends on:** T3, T4, T6
- **What to do:**
  1. Response `InternalServerError` in `components`, with its example, and `'500'` in the 16 operations; `server.unexpected` in the list of fixed codes of `ProblemDetail`.
  2. `info.version` 2.10.0 (minor: a compatible addition, as the 429s of 2.1.0 were) and its entry in the changelog.
  3. A documented 500 must not blind the contract tests: with an operation broken on purpose, Schemathesis must still fail (`not_a_server_error`). If it does not, exclude the 500 in `schemathesis.toml`.
- **Acceptance criteria:**
  - [x] `npx @redocly/cli@2.71.0 lint docs/api/openapi.yaml` without errors and `scripts/check-contract-version.mjs` passes.
  - [x] `node scripts/contract-test.mjs` passes, and fails with the operation broken on purpose.

### [x] T8 — Threat model and project status (~10 min)

- **Layer:** docs
- **Files:** `docs/arquitectura/threat-model.md`, `docs/ia/estado-del-proyecto.md`, `decisiones.md`, `pendientes.md`, `historial.md`
- **Depends on:** T1-T7
- **What to do:**
  1. W18 and P13 to «covered», with their tests; «Open threats» empty again; «Last reviewed».
  2. `decisiones.md`: why a filter and not an `@ExceptionHandler`. `pendientes.md`: remove the entry of W18 and P13, and note what stays out of scope. Status and history.
- **Acceptance criteria:**
  - [x] No row of the threat model is `open`, and the CI's project status check passes.

### [x] T9 — Fixes from the review (~10 min)

- **Layer:** adapter.in (rest), docs
- **Files:** `ApiMalformedRequests.java`, `ApiUnexpectedErrorFilter.java`, `RestExceptionHandler.java`, their tests, `UnexpectedErrorsTests.java`, `docs/api/CHANGELOG.md`, `docs/ia/`
- **Depends on:** T6, T8
- **What to do:** what the `revisor-ddd` agent found: keep Tomcat's 413 for an oversized form (T6 made it a 400); a failure while looking up the user in `POST /api/auth/token` was a 401 without a log (from before this issue); test the `spring.web.error.include-*` properties and the web's log; say in the docs what Tomcat still answers.
- **Acceptance criteria:**
  - [x] An oversized form gives 413, as in `Hexagonal`.
  - [x] A failure looking up the user gives the logged 500, not a 401.
  - [x] Removing one of the three properties breaks a test.

## Global acceptance criteria

**Specific:**

- [ ] An unexpected failure on the web shows `error/500` with the bank's layout, in the language of the request.
- [ ] Any other 4xx on the web without its own page shows the generic one.
- [ ] In the API it gives a 500 `ProblemDetail` with title and detail translated and the code `server.unexpected`, also when it fails before reaching the controller.
- [ ] Neither answer includes the exception's message, and the whole failure is in the log.
- [ ] The errors already translated (400, 401, 403, 404, 415, 422, 429, 503) do not change.
- [ ] W18 and P13 are «covered».

**Fixed:**

- [ ] All tasks and their criteria are checked.
- [ ] `./mvnw verify` ends in `BUILD SUCCESS` (JUnit + ArchUnit + static analysis).
- [ ] `./mvnw spring-boot:run` starts and `GET /actuator/health` returns `{"status":"UP"}`.
- [ ] The phase architecture is respected (dependencies point to the hexagon), verified by ArchUnit.
- [ ] The domain only depends on the JDK (rule D1): n/a (the domain does not change).
- [ ] New tests follow `src/test/CLAUDE.md` (method name in English camelCase + `@DisplayName` in Spanish).
- [ ] No dependencies added beyond the planned ones.
- [ ] `docs/api/openapi.yaml` reflects the change with `info.version` bumped per ADR 0014 and an entry in `docs/api/CHANGELOG.md`, the lint has no errors and `node scripts/contract-test.mjs` passes.
- [ ] Every new user-facing text has its key in `i18n/messages.properties` and in every `messages_*.properties` (ADR 0029).
- [ ] Public and protected production code has its Javadoc in Spanish (ADR 0036; Checkstyle).
- [ ] `docs/arquitectura/threat-model.md` updated (ADR 0030).
- [ ] Any new business term is in `docs/dominio/glosario.md`: n/a.
- [ ] Documentation written or changed by this plan is in English.
- [ ] Project status updated: `estado-del-proyecto.md`, `decisiones.md`, `pendientes.md` and a row in `historial.md`.

## Risks and open questions

- **Answered (2026-12-28):** the user wants the generic `error/4xx` page too: on the web, a 400 (`/accounts/not-a-uuid`) also got the Whitelabel page. It is part of T1.
- If the common layout is what fails, `error/500` fails too and the container's page appears. Accepted: the page uses the same fragments as the 403 and the 404.
- A failure after part of the response has been sent cannot be turned into our answer; it is only logged.
- Catalan and Basque texts add to the pending native review (`pendientes.md`).
