# 0008 · Authentication and roles with Spring Security

- **Status:** accepted · 2026-10-25 (issue #50) · extended by [ADR 0012](0012-customer-self-sign-up.md) (customer self sign-up) · amended by [ADR 0015](0015-jwt-bearer-api.md) (the API uses JWT Bearer tokens instead of HTTP Basic) · amended by [ADR 0024](0024-oauth2-oidc-auth0.md) (the web also signs in with Auth0, linked to the local user) · amended on 2026-12-28 (#290: session timeouts)

## Context

Until now anyone could see every account. The application needs a login with two roles: an **admin** who sees every account and opens accounts, and a **user** (customer) who only sees and operates their own accounts. Both channels need it: the Thymeleaf web and the REST API. `CLAUDE.md` only allows dependencies beyond Lombok, Immutables, Thymeleaf, Mockito and ArchUnit when an ADR justifies them.

## Decision

Add `spring-boot-starter-security` (and `spring-security-test` in test scope):

- **Authentication** by Spring Security: form login with a custom page (`/login`) and session on the web (CSRF on); HTTP Basic, stateless and without CSRF on `/api/**`. Two `SecurityFilterChain` beans, one per channel, so the web and the REST sides own their own rules.
- **Users** in memory with BCrypt-hashed passwords: the `demo` profile defines the demo users; otherwise one admin comes from environment variables.
- **Roles on URLs** (Spring): only an admin opens accounts.
- **Ownership is an application rule, not a Spring rule:** `CheckingAccountService` receives a `Caller` (username + admin flag) and only lets a user reach their own accounts; a foreign account is reported as not found (404) so its existence is not revealed. Identity never enters `domain`.
- Security classes live in `presentation` (shared helpers in its root package, one chain per channel package), so `LayeredArchitectureTests` keeps passing.

## Alternatives

- **A hand-made session filter:** no dependency, but it would reimplement password hashing, CSRF, session fixation protection and HTTP Basic — easy to get wrong and not what a real project would do.
- **Authorization with method security (`@PreAuthorize`) on the application service:** it would put Spring annotations on the use cases and make ownership depend on the framework; a plain `Caller` keeps the rule testable without Spring and portable to phase 2.
- **OAuth2/OIDC with an external identity provider:** realistic, but needs extra infrastructure for a local practice project.

## Consequences

- Every `@WebMvcTest` imports its channel's security chain and runs with a mock user (`@WithMockUser`); web form tests send a CSRF token.
- No `thymeleaf-extras-springsecurity`: the web header gets the username from a `@ControllerAdvice`, so no further dependency is needed.
- End-to-end tests log in (cookie session) or send Basic credentials.
- The API now requires credentials (401 without them, 403 without the role), documented in `openapi.yaml` with a `basicAuth` scheme.
- Hardening done after the review: the H2 console is admin-only (same-origin frames, no CSRF on its own forms) and the public `/actuator/health` shows only the status.
- **Accepted risks** (local practice project): a user can learn whether an IBAN exists by trying a transfer (404 vs 201), which is inherent to transferring to any account; there is no limit on login attempts.
- In phase 2 the chains become part of the `adapter.in.web` / `adapter.in.rest` adapters and `Caller` travels through the input ports.

## Amendment · Session timeouts (#290, 2026-12-28)

A web session that stayed active never expired, and the idle timeout was Spring Boot's default, written down nowhere. OWASP's Session Management guide asks to document both timeouts and to enforce them on the server.

| Timeout | Value | Property | Enforced by | Bound (NIST SP 800-63B-4, AAL2) |
| ------- | ----- | -------- | ----------- | ------------------------------- |
| Idle | 30 minutes | `server.servlet.session.timeout` | the servlet container | 1 hour |
| Maximum lifetime | 8 hours | `app.security.session.max-lifetime` | `SessionLifetimeFilter` | 24 hours |

- **Why these values:** 8 hours cover a working day and 30 minutes keep what already applied. OWASP's 2-5 idle minutes for high-value applications are too short for a demo.
- **Counted from the creation of the session,** which survives the change of id at sign-in. So it is never longer than counting from the sign-in, and it needs no new state. It can be shorter: whoever signs in on a session that was already open, for example after a long time on the public pages, keeps its age.
- **What the user sees:** the same as with the idle timeout. The filter runs before Spring Security reads the session, so the request is anonymous: redirect to `/login`, or 401 with `HX-Redirect` for htmx. A plain form sent at that moment gets the 403 page, because its CSRF token lived in the session.
- **Relation with Auth0:** ending our session does not end Auth0's. If Auth0's is still alive, the customer can come back without typing the password; whoever only stole our cookie cannot. The same happens to someone who presses «Cerrar sesión» once our session has expired: they get the 403 page and Auth0's session stays open, so on a shared computer the next person could come in (accepted, `docs/ia/pendientes.md`). Asking Auth0 for the password again (`max_age` or `prompt=login`) was rejected: the aim is to limit a stolen cookie of ours.
- **The API is not affected:** it has no session, and its tokens have their own lifetime (ADR 0015).
