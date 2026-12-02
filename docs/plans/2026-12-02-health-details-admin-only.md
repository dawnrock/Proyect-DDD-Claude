# Plan: Health details for the administrator only

- **Issue:** [#243](https://github.com/dawnrock/Proyect-DDD-Claude/issues/243)
- **Type:** fix
- **Phase:** 2 · Hexagonal architecture
- **Base branch:** `Hexagonal`
- **Date:** 2026-12-02
- **Status:** in progress
- **Total estimate:** ~20 min (2 tasks)

## Goal

Close the open threat **W17** of the threat model (#231, OWASP A01/A05).

- **Current behaviour:** `application.properties` sets `management.endpoint.health.show-details=when-authorized` with no `management.endpoint.health.roles`. For Spring Boot, "authorized" then means **any authenticated user**, so a signed-in customer (`ada`) sees the details of `/actuator/health`: the database, the disk space and the other components.
- **Expected behaviour:** only the **administrator** (`ROLE_ADMIN`) sees the details. Anonymous visitors and customers get only `{"status":"UP"}`.

The fix is one property, `management.endpoint.health.roles=ADMIN`, plus the test that proves it.

### Out of scope

- `/actuator/info` and the exposure list (`health,info`) do not change.
- The status code and the public `{"status":"UP"}`: Render's health check and the README keep working.
- A bearer token on `/actuator/health`: the actuator is served by the web filter chain (session), not the API chain, so tokens are not involved.

## Context

| Layer / package | File | Change |
| --------------- | ---- | ------ |
| config | `src/main/resources/application.properties` | Add `management.endpoint.health.roles=ADMIN` and fix the comment (#50 → #243). |
| tests | `src/test/java/com/dawnrock/ddd/DddLabApplicationTests.java` | A full start-up test with real HTTP: anonymous, customer and administrator. |
| docs | `docs/arquitectura/threat-model.md`, `docs/ia/*.md` | W17 → covered. |

Technical decisions:

- **`roles=ADMIN`, not `ROLE_ADMIN`.** Spring Boot checks the roles with `request.isUserInRole`, and Spring Security adds the `ROLE_` prefix. It works the same for a form sign-in and for an Auth0 user linked to the administrator, because both get `ROLE_ADMIN` from the database (`LinkedOidcUserService`).
- **`show-components` is not set.** It follows `show-details`, so customers do not see the component names either.
- **The test goes in `DddLabApplicationTests`**, next to `theH2ConsoleIsAdministratorOnlyAndThePublicHealthShowsNoDetails`, which already checks the anonymous case. It reuses `loginAs` and sends `Accept: application/json` (the existing `send` asks for `text/html`), so it needs a small helper.
- **Not a slice test:** the behaviour comes from the actuator auto-configuration and the security chain together, which only a full start-up has.

## Tasks

### [x] T1 — Reproduce and fix: customers do not see the health details (~10 min)

- **Layer:** config · tests
- **Files:** `src/test/java/com/dawnrock/ddd/DddLabApplicationTests.java`, `src/main/resources/application.properties`
- **Depends on:** —
- **What to do:**
  1. Write the test first, in the nested class that has `loginAs`: `GET /actuator/health` with `Accept: application/json`:
     - anonymous → 200, `"status":"UP"`, no `components`;
     - `ada` (customer) → 200, `"status":"UP"`, no `components` and no `diskSpace`;
     - `admin` → 200, with `components`, `db` and `diskSpace`.
  2. Run it: the customer case fails (red), which reproduces W17.
  3. Add `management.endpoint.health.roles=ADMIN` and update the comment: details for the administrator only (#243, W17).
- **Acceptance criteria:**
  - [x] The new test is red before the property and green after it.
  - [x] Sabotage: without the property, the customer case fails again.
  - [x] The existing health and H2 console test keeps passing.

### [ ] T2 — Threat model and project status (~10 min)

- **Layer:** docs
- **Files:** `docs/arquitectura/threat-model.md`, `docs/ia/pendientes.md`, `decisiones.md`, `estado-del-proyecto.md`, `historial.md`
- **Depends on:** T1
- **What to do:**
  1. Threat model (step 6.3 of `implement-plan`): W17 becomes **covered** (`management.endpoint.health.roles=ADMIN`, the test). Remove its row from «Open threats» and update «Last reviewed».
  2. `pendientes.md`: remove the W17 entry. `decisiones.md`: record the rule (health details only for `ADMIN`). Update the status and add the history row.
- **Acceptance criteria:**
  - [ ] The model says W17 is covered, and the open threats are W10/P7 (#232) and S8 (#244).
  - [ ] Status, decisions, pending items and history are updated.

## Global acceptance criteria

**Specific:**

- [ ] Anonymous visitors and customers get only `{"status":"UP"}` from `/actuator/health`; the administrator gets the details.
- [ ] The threat model (W17 → covered) and `pendientes.md` are updated.

**Fixed:**

- [ ] All tasks and their criteria are checked.
- [ ] `./mvnw verify` ends in `BUILD SUCCESS` (JUnit + ArchUnit).
- [ ] `./mvnw spring-boot:run` starts and `GET /actuator/health` returns `{"status":"UP"}`.
- [ ] The phase architecture is respected (hexagonal: dependencies point to the hexagon), verified by ArchUnit (n/a: configuration only).
- [ ] The domain only depends on the JDK (rule D1, which also rejects Lombok; ADR 0009 and 0026), verified by ArchUnit.
- [ ] New tests follow `src/test/CLAUDE.md` (method name in English camelCase + `@DisplayName` in Spanish).
- [ ] No dependencies added beyond the planned ones (or justified in an ADR).
- [ ] If the API changes: … (n/a: the actuator is not part of `openapi.yaml`, and its public answer does not change).
- [ ] Any new business term is in `docs/dominio/glosario.md` (n/a).
- [ ] Documentation written or changed by this plan is in English.
- [ ] Project status updated: issue status and next step in `docs/ia/estado-del-proyecto.md` (kept short), new decisions in `decisiones.md`, pending items in `pendientes.md` and a row in `historial.md`.

## Risks and open questions

- **Monitoring that reads the details with a customer account** would lose them. There is none: Render only checks the status code.
- **None open:** the issue fixes the behaviour, and no decision of the user is needed.
