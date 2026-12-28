# Plan: Signing out of an expired session also ends Auth0's

- **Issue:** [#294](https://github.com/dawnrock/Proyect-DDD-Claude/issues/294)
- **Type:** fix
- **Phase:** 2 · Hexagonal architecture
- **Base branch:** `Hexagonal`
- **Date:** 2026-12-28
- **Status:** done
- **Total estimate:** ~40 min (5 tasks)

## Goal

**Now:** pressing «Cerrar sesión» once our session has expired shows the 403 page and leaves Auth0's session open, so on a shared computer the next person can come in without a password. **Expected:** the customer is taken to Auth0's logout and back to the login page; without Auth0, straight to `/login?logout`. The normal sign-out and the CSRF protection of a live session do not change.

### Out of scope

- Other forms sent on an expired session: they keep the 403 page.
- An htmx sign-out on an expired session (#126) keeps its `HX-Redirect` to the login. The form has not been boosted since Auth0 arrived (`hx-boost="false"`), so the page never sends it.
- Asking Auth0 for the password at every sign-in (rejected in #290), and ending Auth0's session when ours expires and nobody presses «Cerrar sesión».

## Context

- `CsrfFilter` tells the two cases apart: `MissingCsrfTokenException` when the session holds no token (expired session) and `InvalidCsrfTokenException` when it does. Only the first one changes.
- **A signed-in session may also hold no token yet** (right after the sign-in, before any page with a form is rendered). So the new path also requires that nobody is signed in; otherwise the customer would leave Auth0 and stay signed in with us.
- The `id_token_hint` was in the expired session. Auth0's documentation says that `/oidc/logout` accepts `client_id` and `post_logout_redirect_uri` instead, that the URL must be in the application's *Allowed Logout URLs* (ours is already there), and that **without the hint it asks the user to confirm**.
- **No new way to attack:** without a token, another site can only cause a visit to Auth0's logout, which it can already link to, and Auth0 asks for confirmation.
- `WebSecurityConfig` is at PMD's coupling limit (20), so the sign-out code moves to its own class instead of growing there.

| Layer / package | File | Change |
| --------------- | ---- | ------ |
| `adapter.in.web` | `src/main/java/com/dawnrock/ddd/adapter/in/web/WebLogout.java` | New, package-private: where a sign-out ends, with a live session (`logoutSuccess`, moved) and with an expired one |
| `adapter.in.web` | `src/main/java/com/dawnrock/ddd/adapter/in/web/WebSecurityConfig.java` | Uses `WebLogout` in `logout` and in the access denied handler |
| tests | `WebSecurityTests.java`, `WebSecurityConfigOAuth2Tests.java` | Expired sign-out without and with Auth0; a live session stays protected |
| docs | ADR 0008, ADR 0024, threat model, `docs/deploy/render.md`, `docs/ia/*` | Decision, new row W19, owner check and status |

No domain, application or persistence change, and no new dependency.

## Tasks

### [x] T1 — Move the sign-out to its own class (~5 min)

- **Layer:** adapter.in
- **Files:** `WebLogout.java`, `WebSecurityConfig.java`
- **Depends on:** —
- **What to do:**
  1. Move `logoutSuccess` to `WebLogout` without changing its behaviour; `WebSecurityConfigOAuth2Tests` and `WebSecurityTests` already cover it.
- **Acceptance criteria:**
  - [x] `./mvnw verify` passes without touching any test.

### [x] T2 — Signing out of an expired session (~15 min)

- **Layer:** adapter.in
- **Files:** `WebLogout.java`, `WebSecurityConfig.java`, `WebSecurityTests.java`, `WebSecurityConfigOAuth2Tests.java`
- **Depends on:** T1
- **What to do:**
  1. First, the failing tests: `POST /logout` without session or token redirects to `/login?logout` without Auth0, and with Auth0 to `https://<domain>/oidc/logout` with `client_id`, `post_logout_redirect_uri={baseUrl}/login?logout` and no `id_token_hint`; the same with a session older than its maximum (#290).
  2. Tests that must keep passing: a signed-in user without a token, or with an invalid one, gets 403 and stays signed in; another form without a token gets 403; the htmx sign-out keeps its `HX-Redirect`.
  3. Write an `AccessDeniedHandler` that takes `POST /logout` with `MissingCsrfTokenException` and nobody signed in, and delegates everything else to `HtmxLoginRedirect`. Encode the query parameters.
- **Acceptance criteria:**
  - [x] The new tests pass, and they fail without the handler.
  - [x] Without the «nobody signed in» condition, the test of the signed-in user fails.

### [x] T3 — Try it in the running application (~5 min)

- **Layer:** tests
- **Files:** —
- **Depends on:** T2
- **What to do:**
  1. Start with `--app.security.session.max-lifetime=1m`, sign in, wait and send the sign-out form: once without Auth0 and once with made-up `app.auth.auth0.*` values, reading only the `Location` header.
- **Acceptance criteria:**
  - [x] Without Auth0 it answers 302 to `/login?logout`; with it, 302 to the tenant's `/oidc/logout`.

### [x] T4 — Decision, threat model and status (~5 min)

- **Layer:** docs
- **Files:** `docs/adr/0008-spring-security.md`, `docs/adr/0024-oauth2-oidc-auth0.md`, `docs/arquitectura/threat-model.md`, `docs/deploy/render.md`, `docs/ia/*`
- **Depends on:** T3
- **What to do:**
  1. ADR 0024: the sign-out without `id_token_hint` and Auth0's confirmation. ADR 0008: its amendment of #290 stops accepting this case.
  2. Threat model: row W19 (**S**, the next person on a shared computer comes in with Auth0's session), covered when the customer signs out and accepted when our session simply expires.
  3. `docs/deploy/render.md`: the owner check. `docs/ia/`: remove the pending item of #290 and update the status.
- **Acceptance criteria:**
  - [x] No current document says that signing out of an expired session leaves Auth0's open.

### [x] T5 — Corrections of the review (~10 min)

- **Layer:** adapter.in, docs
- **Files:** `WebLogout.java`, `WebSecurityTests.java`, ADR 0008 and 0024
- **Depends on:** T4
- **What was done:**
  1. With nobody signed in, a token of the old session (`InvalidCsrfTokenException`, when another tab has already opened a new session) also leads to the login. T2 only covered the missing token.
  2. ADR 0008 names the exception of the sign-out, and ADR 0024 the case of the local login.
- **Acceptance criteria:**
  - [x] The new test fails before the change and passes after it.

Deviations: T3 used a maximum lifetime of 20 seconds instead of 1 minute, and `spotbugs-exclude.xml` has a new exclusion, limited to `WebLogout.ofExpiredSession`, with its reason.

## Global acceptance criteria

**Specific:**

- [x] Signing out of an expired session never shows the 403 page.
- [x] A live session cannot be closed without its CSRF token.

**Fixed:**

- [x] All tasks and their criteria are checked.
- [x] `./mvnw verify` ends in `BUILD SUCCESS` (JUnit + ArchUnit + static analysis).
- [x] `./mvnw spring-boot:run` starts and `GET /actuator/health` returns `{"status":"UP"}`.
- [x] The phase architecture is respected (dependencies point to the hexagon), verified by ArchUnit.
- [x] The domain only depends on the JDK (rule D1, which also rejects Lombok; ADR 0009 and 0026), verified by ArchUnit.
- [x] New tests follow `src/test/CLAUDE.md` (method name in English camelCase + `@DisplayName` in Spanish).
- [x] No dependencies added beyond the planned ones (or justified in an ADR).
- [x] If the API changes: n/a.
- [x] Every new user-facing text has its key in every `messages_*.properties` (ADR 0029): n/a, `/login?logout` already has its notice.
- [x] Public and protected production code has its Javadoc in Spanish (ADR 0036; Checkstyle).
- [x] `docs/arquitectura/threat-model.md` updated (ADR 0030).
- [x] Any new business term is in `docs/dominio/glosario.md`: n/a.
- [x] Documentation written or changed by this plan is in English.
- [x] Project status updated: issue status and next step in `docs/ia/estado-del-proyecto.md` (kept short), new decisions in `decisiones.md`, pending items in `pendientes.md` and a row in `historial.md`.

## Risks and open questions

Approved by the user on 2026-12-28 with the recommendations below.

- **Is Auth0's confirmation acceptable?** Recommendation: yes. It only appears on an expired session, and Auth0 recommends not to skip it. Whoever leaves without confirming keeps Auth0's session open, but the page tells them. Turning it off is a setting of the whole tenant. Keeping the ID token in a cookie to avoid it would leave personal data in the browser.
- **Why not `/v2/logout`?** Auth0 recommends the OIDC endpoint, and its documentation, read through a web search (auth0.com is not reachable from this session), does not say whether `/v2/logout` skips the confirmation.
- **Risk:** Auth0's real answer cannot be tested here. Owner check on Render after the deploy: sign in, leave the page open for more than 30 minutes, press «Cerrar sesión», confirm in Auth0 and check that signing in asks for the password.
