# Plan: Absolute and idle session timeouts on the web

- **Issue:** [#290](https://github.com/dawnrock/Proyect-DDD-Claude/issues/290)
- **Type:** fix
- **Phase:** 2 · Hexagonal architecture
- **Base branch:** `Hexagonal`
- **Date:** 2026-12-28
- **Status:** done
- **Total estimate:** ~45 min (5 tasks)

## Goal

A web session that stays active never expires today: only Spring Boot's implicit 30-minute idle timeout applies, and no document decides it. The web must end every session at a maximum age, checked on the server, and both timeouts must be explicit and documented (OWASP Session Management, ASVS 5.0 V7.1 and V7.3). Signing in, signing out and what an expired session shows do not change.

### Out of scope

- The API: it is stateless, and its tokens have their own lifetime (ADR 0015, ADR 0024).
- Shortening Auth0's own session (tenant configuration) or forcing Auth0 to ask for the password again; see the open questions.
- A limit on concurrent sessions, closing other sessions remotely, and a shared session store.

## Context

- The servlet container already records when a session was created, and `changeSessionId()` at sign-in keeps that instant. Measuring from the creation needs no new state and is never longer than measuring from the sign-in.
- An expired session is invalidated **before** Spring Security loads its context, so the rest of the chain sees an anonymous request. `HtmxLoginRedirect` already covers that case: redirect to `/login`, or 401 with `HX-Redirect` for htmx.
- A plain (non-htmx) POST on an expired session gets the 403 page, because its CSRF token lived in the session. The idle timeout already behaves like this.

| Layer / package | File | Change |
| --------------- | ---- | ------ |
| `adapter.in.web` | `src/main/java/com/dawnrock/ddd/adapter/in/web/SessionLifetimeProperties.java` | New record, `app.security.session.max-lifetime` (8 h by default, must be positive) |
| `adapter.in.web` | `src/main/java/com/dawnrock/ddd/adapter/in/web/SessionLifetimeFilter.java` | New filter: invalidates a session older than the maximum |
| `adapter.in.web` | `src/main/java/com/dawnrock/ddd/adapter/in/web/WebSecurityConfig.java` | Registers the filter in the web chain |
| configuration | `src/main/resources/application.properties` | `server.servlet.session.timeout=30m` and `app.security.session.max-lifetime=8h` |
| docs | `docs/adr/0008-spring-security.md`, `docs/arquitectura/threat-model.md`, `docs/ia/*` | Decision, row W5 and project status |

## Tasks

### [x] T1 — Session lifetime properties and filter (~10 min)

- **Layer:** adapter.in
- **Files:** `SessionLifetimeProperties.java`, `SessionLifetimeFilter.java` and `SessionLifetimeFilterTests.java`, in `adapter.in.web`
- **Depends on:** —
- **What to do:**
  1. Write the tests first, with `MockHttpServletRequest`, `MockHttpSession` and a fixed `Clock` placed relative to `session.getCreationTime()`: just below the maximum the session is kept; at the maximum it is invalidated; without a session none is created; the chain always continues.
  2. Write the record in the style of `LoginAttemptsProperties` (default in the compact constructor, `IllegalStateException` if zero or negative).
  3. Write the filter as a package-private `OncePerRequestFilter` that uses `getSession(false)` and the core's `Clock` when there is one (`ObjectProvider<Clock>`, as in `PendingIdentitySession`). It is not a bean, so Spring Boot does not also register it for `/api/**`.
- **Acceptance criteria:**
  - [x] `./mvnw test -Dtest=SessionLifetimeFilterTests` passes.

### [x] T2 — Filter in the web chain (~10 min)

- **Layer:** adapter.in
- **Files:** `WebSecurityConfig.java`, `WebSecurityTests.java`
- **Depends on:** T1
- **What to do:**
  1. First, a failing test: a signed-in session older than the maximum asks for `/` and is redirected to `/login`; the same request with `HX-Request: true` gets 401 with `HX-Redirect: /login`; a younger session gets its page.
  2. Register the filter with `addFilterBefore(…, SecurityContextHolderFilter.class)` and enable the properties. Check that the `@WebMvcTest` classes that import `WebSecurityConfig` still start.
- **Acceptance criteria:**
  - [x] The new cases of `WebSecurityTests` pass, and they fail if the filter is removed.

### [x] T3 — Explicit timeouts in the configuration (~5 min)

- **Layer:** config
- **Files:** `src/main/resources/application.properties`
- **Depends on:** T2
- **What to do:**
  1. Add `server.servlet.session.timeout=30m` and `app.security.session.max-lifetime=8h`, with a comment in Spanish that gives the reason and the ADR.
- **Acceptance criteria:**
  - [x] With `--app.security.session.max-lifetime=1m`, a session in the browser goes to `/login` after one minute although it is being used.

### [x] T4 — Decision, threat model and status (~10 min)

- **Layer:** docs
- **Files:** `docs/adr/0008-spring-security.md`, `docs/arquitectura/threat-model.md`, `docs/ia/estado-del-proyecto.md`, `decisiones.md`, `historial.md`
- **Depends on:** T3
- **What to do:**
  1. Add to ADR 0008 both timeouts, their reason and their bounds (NIST SP 800-63B-4, AAL2: 1 h idle, 24 h overall), and how they relate to Auth0: when our session ends, Auth0's may still be alive, so the customer can come back without typing the password. Whoever only stole our cookie cannot.
  2. Update row W5 and the «Last reviewed» date of the threat model.
  3. Update the project status and its annexes.
- **Acceptance criteria:**
  - [x] Row W5 names both timeouts and links the ADR and `SessionLifetimeFilter`.

### [x] T5 — Corrections of the review (~10 min)

- **Layer:** adapter.in, docs
- **Files:** `WebSecurityTests.java`, `DddLabApplicationTests.java`, ADR 0008, `docs/ia/pendientes.md`
- **Depends on:** T4
- **What was done:**
  1. An htmx POST on an old session leads to the login and does nothing (the usual path of the account operations).
  2. A test fixes both timeouts of `application.properties`.
  3. The ADR and the pending items say that signing out of an expired session does not reach Auth0, and that the signed-in time can be shorter than 8 hours.
- **Acceptance criteria:**
  - [x] Without the filter and without the idle timeout, the new tests fail.

Deviation from T2: building the 403 page moved from `WebSecurityConfig` to `HtmxLoginRedirect.forPages`, because the class went over PMD's coupling limit.

## Global acceptance criteria

**Specific:**

- [x] An active web session ends at its maximum lifetime, decided by the server.
- [x] Both timeouts are explicit in `application.properties` and justified in the ADR.
- [x] The API chain does not change.

**Fixed:**

- [x] All tasks and their criteria are checked.
- [x] `./mvnw verify` ends in `BUILD SUCCESS` (JUnit + ArchUnit + static analysis).
- [x] `./mvnw spring-boot:run` starts and `GET /actuator/health` returns `{"status":"UP"}`.
- [x] The phase architecture is respected (dependencies point to the hexagon), verified by ArchUnit.
- [x] The domain only depends on the JDK (rule D1, which also rejects Lombok; ADR 0009 and 0026), verified by ArchUnit.
- [x] New tests follow `src/test/CLAUDE.md` (method name in English camelCase + `@DisplayName` in Spanish).
- [x] No dependencies added beyond the planned ones (or justified in an ADR).
- [x] If the API changes: n/a.
- [x] Every new user-facing text has its key in every `messages_*.properties` (ADR 0029): n/a unless the notice of the open questions is added.
- [x] Public and protected production code has its Javadoc in Spanish (ADR 0036; Checkstyle).
- [x] `docs/arquitectura/threat-model.md` updated (ADR 0030).
- [x] Any new business term is in `docs/dominio/glosario.md`: n/a.
- [x] Documentation written or changed by this plan is in English.
- [x] Project status updated: issue status and next step in `docs/ia/estado-del-proyecto.md` (kept short), new decisions in `decisiones.md`, pending items in `pendientes.md` and a row in `historial.md`.

## Risks and open questions

Approved by the user on 2026-12-28 with the recommendations below.

- **Which maximum lifetime?** Recommendation: 8 hours, the top of OWASP's example for a working day and well below the 24 hours of AAL2. It is one property, so changing it later needs no code.
- **Keep 30 minutes of inactivity?** Recommendation: yes. It is what applies today and is below the 1 hour of AAL2. OWASP's example for high-value applications is 2-5 minutes, too short for a demo.
- **Should Auth0 ask for the password again when our session reaches its maximum?** Recommendation: no. It needs `max_age` or `prompt=login` in the authorization request, and the aim here is to limit a stolen cookie of ours, which this plan already does.
- **Should the login page say that the session expired?** Recommendation: no, as with the idle timeout today. If wanted, it is one more key in the four languages.
- **Risk:** an operation half-way when the session ends is lost and must be typed again, as already happens with the idle timeout.
