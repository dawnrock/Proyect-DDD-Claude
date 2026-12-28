# Plan: the error pages keep the user in the header

- **Issue:** [#302](https://github.com/dawnrock/Proyect-DDD-Claude/issues/302)
- **Type:** fix
- **Phase:** 2 · Hexagonal architecture
- **Base branch:** `Hexagonal`
- **Date:** 2026-12-28
- **Status:** in progress
- **Total estimate:** ~15 min (2 tasks)

## Goal

With a session open, the 404 page of an unknown address, the generic 4xx page and the 500 page show the header of somebody who has not signed in: no username, no «Cerrar sesión» and, for the administrator, no «Libro mayor». It looks as if the session were gone, and it is not. Expected: those pages carry the same header as the rest, and signing out from them works. Without a session nothing changes.

### Out of scope

- The 404 of an unknown address **without** a session: it goes to the login, as today.
- The API: an unknown path under `/api` keeps its answer, and so does the JSON of the error controller.
- What Tomcat answers by itself (its own HTML page, `pendientes.md`).

## Context

What the code does today and what the design rests on (tried on a copy of the project):

- **Cause.** Spring Boot's error controller (`BasicErrorController`) renders those pages, and `WebModelAdvice`, which gives the header its data, is limited to the package `adapter.in.web`. The 404 of an account and the 403 are right because `WebExceptionHandler` adds the data by hand.
- **Fix: the advice also covers Spring Boot's `ErrorController`** (`assignableTypes`). It keeps leaving the REST controllers out, which is why it is limited at all. The error controller's JSON answer does not use the model, so it stays the same.
- **One page stays as it is: an address the firewall rejects** (`/login%25`, 400). It is rejected before the security chain, so there is no CSRF token and a «Cerrar sesión» there would be refused with a 403. The advice only gives the user when the request has its token: better no button than one that does not work.
- **No new failures on the 500 page:** the user and the role come from the session in memory, not from the database.
- Tried result: user and working logout on `/no-existe`, `/accounts/no-es-un-uuid` and a failing `/`; the 633 tests of the web adapter and `UnexpectedErrorsTests` stay green.
- `@WebMvcTest` does not reach the error controller (#282): the tests go in `UnexpectedErrorsTests`, with a real port.

| Layer / package | File | Change |
| --------------- | ---- | ------ |
| `adapter.in.web` | `src/main/java/com/dawnrock/ddd/adapter/in/web/WebModelAdvice.java` | Also covers `ErrorController`; the user only with a CSRF token |
| tests | `src/test/java/com/dawnrock/ddd/UnexpectedErrorsTests.java` | The header of the error pages |

## Tasks

### [x] T1 — The header's data reaches Spring Boot's error pages (~10 min)

- **Layer:** adapter.in
- **Files:** `WebModelAdvice`, `UnexpectedErrorsTests`
- **Depends on:** —
- **What to do:**
  1. Red: with a session, the 404, 400 and 500 pages show the username and the logout form with its token; signing out from the 404 page ends in `/login?logout`; the administrator also sees «Libro mayor» and a customer does not.
  2. Green: `assignableTypes = ErrorController.class`, and the user only when the request has its CSRF token. Update the Javadoc, which says that the error pages have no session.
  3. Tests that already pass and must keep passing: without a session, an unknown stylesheet (`/css/no-existe.css`) shows no logout button; the page of a rejected address shows none either; the JSON answer has only its four fields.
- **Acceptance criteria:**
  - [x] The tests of step 1 fail before the change and pass after it.
  - [x] Without the CSRF condition, the test of the rejected address fails (checked by breaking it).
  - [x] The ArchUnit rules pass.

### [ ] T2 — Documentation (~5 min)

- **Layer:** docs
- **Files:** `docs/ia/decisiones.md`, `historial.md`, `estado-del-proyecto.md`
- **Depends on:** T1
- **What to do:**
  1. Correct the decision of #282 («Web: only templates»): the header's data now reaches them through `WebModelAdvice`, and why the rejected address is left out. Update the status and the history.
- **Acceptance criteria:**
  - [ ] `node scripts/check-analysis-docs.mjs` passes.

## Global acceptance criteria

**Specific:**

- [ ] With a session, no error page of the bank looks signed out, except the one of an address the firewall rejects.
- [ ] «Cerrar sesión» works wherever it is shown.

**Fixed:**

- [ ] All tasks and their criteria are checked.
- [ ] `./mvnw verify` ends in `BUILD SUCCESS` (JUnit + ArchUnit + static analysis).
- [ ] `./mvnw spring-boot:run` starts and `GET /actuator/health` returns `{"status":"UP"}`.
- [ ] The phase architecture is respected (layers: each layer only uses the one below / hexagonal: dependencies point to the hexagon), verified by ArchUnit.
- [ ] The domain only depends on the JDK (rule D1, which also rejects Lombok; ADR 0009 and 0026), verified by ArchUnit.
- [ ] New tests follow `src/test/CLAUDE.md` (method name in English camelCase + `@DisplayName` in Spanish).
- [ ] No dependencies added beyond the planned ones (or justified in an ADR).
- [ ] If the API changes: `docs/api/openapi.yaml` reflects it with `info.version` bumped per ADR 0014 and an entry in `docs/api/CHANGELOG.md`, `npx @redocly/cli lint docs/api/openapi.yaml` has no errors and `node scripts/contract-test.mjs` passes (otherwise, "n/a").
- [ ] Every new user-facing text has its key in `i18n/messages.properties` and in every `messages_*.properties` (ADR 0029).
- [ ] Public and protected production code has its Javadoc in Spanish (ADR 0036; Checkstyle).
- [ ] If it touches security: `docs/arquitectura/threat-model.md` updated (ADR 0030; otherwise, "n/a").
- [ ] Any new business term is in `docs/dominio/glosario.md`.
- [ ] Documentation written or changed by this plan is in English.
- [ ] Project status updated: issue status and next step in `docs/ia/estado-del-proyecto.md` (kept short), new decisions in `decisiones.md`, pending items in `pendientes.md` and a row in `historial.md`.

## Risks and open questions

- A new page rendered outside the security chain would show no user. It is the same behaviour as today, not a failure.
- No open questions.
