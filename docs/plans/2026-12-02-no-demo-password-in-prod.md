# Plan: Production does not start with the demo password

- **Issue:** [#242](https://github.com/dawnrock/Proyect-DDD-Claude/issues/242)
- **Type:** fix
- **Phase:** 2 · Hexagonal architecture
- **Base branch:** `Hexagonal`
- **Date:** 2026-12-02
- **Status:** done
- **Total estimate:** ~30 min (3 tasks)

## Goal

Close the open threat **W16** of the threat model (#231).

Production runs with `SPRING_PROFILES_ACTIVE=demo,prod`, so it loads the demo users (`admin`, `ada`, `grace`, `alan`) with the hash of the public password `demo` from the README. Only the operator's `APP_SECURITY_USERS_*` replace them. If a public deployment kept `demo`, anyone could get in:
- in the realistic mode, anyone with an Auth0 account could link the **administrator** to themselves;
- in the emergency rollback (`APP_AUTH_LOCAL=true`), anyone could sign in as the administrator directly.

From now on, the application **does not start with the `prod` profile** if a configured user can sign in with the password `demo`. The error names the users. Local runs and tests (no `prod`) do not change.

Decided with the user on 2026-12-02:
- **The trigger is the `prod` profile**, in either authentication mode, not only the realistic mode the issue mentions. That also covers the rollback.
- **The owner check is done:** Claude checked Render's variables through its API, without printing any value. All four `APP_SECURITY_USERS_*_PASSWORDHASH` of both services are their own hashes, not `demo`, and `APP_ADMIN_*` are not set. The checker was validated with the repository's demo hash, which it detects. Deploying this change will not stop the service.

### Out of scope

- Passwords other than `demo`: no strength policy.
- Users who signed up themselves (customers in the database). Only the **configured** users carry a password from configuration: `app.security.users[*]` and `APP_ADMIN_*`.
- The `Monolithic` service (frozen branch).

## Context

| Layer / package | File | Change |
| --------------- | ---- | ------ |
| `adapter.in` | `DemoPasswordCheck.java` (new), next to `RealisticModeCheck` | A `@Configuration` with `@Profile("prod")`. It checks `SecurityUsersProperties` (each hash, with `PasswordEncoder.matches("demo", hash)`) and `APP_ADMIN_PASSWORD`. |
| tests | `DemoPasswordCheckTests` (new, `ApplicationContextRunner`), `ProdProfileTests` | Unit-level and full start-up behaviour. |
| docs | `docs/deploy/render.md`, `docs/arquitectura/threat-model.md`, `docs/ia/*.md` | W16 → covered; the operator note becomes a guard. |

Technical decisions:

- **A BCrypt match, not a hash comparison.** Every hash of `demo` has a different salt, so comparing strings would miss a freshly generated demo hash. `PasswordEncoder.matches("demo", hash)` catches any of them. It costs one BCrypt check per configured user (4 today, about 100 ms each), only at start-up and only with `prod`.
- **`APP_ADMIN_PASSWORD`** is a plain password, so it is compared as it is.
- **A separate class** (`DemoPasswordCheck`) rather than more code in `RealisticModeCheck`. That class is about the Auth0 mode; this one is about the profile. Each has one reason to change, and the PMD coupling limit stays far away.
- **The message is in Spanish**, like the other start-up errors (an internal message, CLAUDE.md). It names the users and the way out: «… usan la contraseña de demostración: define sus hashes en APP_SECURITY_USERS_* (docs/deploy/render.md)».
- **The `demo` literal** is a named constant documented as the README's demo password, not a magic string.

## Tasks

### [x] T1 — The check, test first (~10 min)

- **Layer:** adapter.in
- **Files:** `src/main/java/com/dawnrock/ddd/adapter/in/DemoPasswordCheck.java`, `src/test/java/com/dawnrock/ddd/adapter/in/DemoPasswordCheckTests.java`
- **Depends on:** —
- **What to do:**
  1. Tests with `ApplicationContextRunner`, registering `SecurityUsersProperties` and a BCrypt `PasswordEncoder`:
     - with `prod` and a user whose hash is the demo one, start-up fails, and the message names that user and `APP_SECURITY_USERS_*`;
     - with `prod` and a freshly generated hash of `demo`, it also fails;
     - with `prod` and `APP_ADMIN_PASSWORD=demo`, it fails;
     - with `prod` and own hashes, it starts;
     - without `prod`, even with the demo users, it starts.
  2. Implement `DemoPasswordCheck`.
- **Acceptance criteria:**
  - [x] The five tests pass. They are red first, because the class does not exist yet.
  - [x] Sabotage: without the `matches` check, the «fresh hash» test fails.
- **Note:** Find Security Bugs reported `HARD_CODE_PASSWORD` on `DemoPasswordCheck`. It is a false positive: `demo` is the public password the check looks for, not a credential the application uses. It has a scoped exclusion (class + pattern) in `spotbugs-exclude.xml` that says why (ADR 0020).

### [x] T2 — Full start-up with `demo,prod` (~10 min)

- **Layer:** tests
- **Files:** `src/test/java/com/dawnrock/ddd/ProdProfileTests.java`
- **Depends on:** T1
- **What to do:**
  1. A test that starts the real application with profiles `demo,prod`, the test Auth0 tenant and an H2 URL. It does not start, and the stack trace names the demo password.
  2. A second test: the same profiles, with every `app.security.users[i].password-hash` overridden by an own hash. It starts. This is what Render does.
- **Acceptance criteria:**
  - [x] Both tests pass. The existing `ProdProfileTests` (`prod` only, no demo users) keep passing.

### [x] T3 — Docs, threat model and project status (~10 min)

- **Layer:** docs
- **Files:** `docs/deploy/render.md`, `docs/arquitectura/threat-model.md`, `docs/ia/pendientes.md`, `decisiones.md`, `estado-del-proyecto.md`, `historial.md`
- **Depends on:** T2
- **What to do:**
  1. In `render.md`, section 1 and «Realistic mode», say that a `prod` deployment with the `demo` password no longer starts, and what the log says.
  2. In the threat model, W16 becomes **covered** (`DemoPasswordCheck`). Update the «Open threats» table, and the accepted-risk row of W3 (it no longer depends only on the operator). Update «Last reviewed». This is step 6.3 of `implement-plan`.
  3. In `pendientes.md`, remove the W16 owner check, with the result of the check of 2026-12-02. In `decisiones.md`, record the rule. Update the status and add the history row.
- **Acceptance criteria:**
  - [x] The model and the docs say W16 is covered. Status, decisions, pending items and history are updated.

### [x] T4 — Review fixes (~5 min)

- **Layer:** adapter.in · docs
- **Files:** `DemoPasswordCheck.java`, `DemoPasswordCheckTests.java`, `threat-model.md`, `docs/ia/*.md`
- **Depends on:** T3
- **What to do:** fix the findings of the `revisor-ddd` review.
  1. **`APP_ADMIN_PASSWORD=demo` without `APP_ADMIN_USERNAME`:** the message used to show `[]`. It now names `APP_ADMIN_PASSWORD`, with a test that failed first.
  2. **Users stored in the database but no longer configured are not checked.**
     - W16 is now «covered / accepted».
     - The limit is recorded in the Javadoc, `decisiones.md` and `pendientes.md`. Closing it means checking the `users` table after Flyway.
  3. **Bean order with `UserStore`:** the fix the review suggested, `@DependsOn`, would break the start-up without `prod`, where this bean does not exist. The order is documented in the Javadoc instead: the application never serves requests, and the corrected configuration overwrites the hashes.
- **Acceptance criteria:**
  - [x] The new test is green, and `./mvnw verify` is green.

## Global acceptance criteria

**Specific:**

- [x] With the `prod` profile, the application does not start if a configured user (`app.security.users[*]` or `APP_ADMIN_PASSWORD`) can sign in with `demo`, in either authentication mode. The error names the users.
- [x] Local runs and tests without `prod` behave as before, the `demo` profile included.
- [x] Render's current configuration passes the check (verified on 2026-12-02), so the deploy does not stop the service.

**Fixed:**

- [x] All tasks and their criteria are checked.
- [x] `./mvnw verify` ends in `BUILD SUCCESS` (JUnit + ArchUnit).
- [x] `./mvnw spring-boot:run` starts and `GET /actuator/health` returns `{"status":"UP"}` (the `demo` profile without `prod`: unaffected).
- [x] The phase architecture is respected (hexagonal: dependencies point to the hexagon), verified by ArchUnit (`DemoPasswordCheck` lives in the shared security support of `adapter.in`).
- [x] The domain only depends on the JDK (rule D1, which also rejects Lombok; ADR 0009 and 0026), verified by ArchUnit.
- [x] New tests follow `src/test/CLAUDE.md` (method name in English camelCase + `@DisplayName` in Spanish).
- [x] No dependencies added beyond the planned ones (or justified in an ADR).
- [x] If the API changes: … (n/a: no API change).
- [x] Any new business term is in `docs/dominio/glosario.md` (n/a).
- [x] Documentation written or changed by this plan is in English.
- [x] Project status updated: issue status and next step in `docs/ia/estado-del-proyecto.md` (kept short), new decisions in `decisiones.md`, pending items in `pendientes.md` and a row in `historial.md`.

## Risks and open questions

- **A future public deployment** (another service or a fork) with `demo,prod` and no `APP_SECURITY_USERS_*` will not start. That is the intended guard, and the log says what to set.
- **Start-up time:** about 0.4 s of BCrypt checks with `prod`. Acceptable.
- **The `demo` profile still runs in production** to load the demo accounts. Splitting «demo accounts» from «demo users» into two profiles would be cleaner, but it is a larger change that this plan does not need.
