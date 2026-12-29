# Threat model

- **Issue:** #231 (OWASP A04:2021) · **Decision:** [ADR 0030](../adr/0030-threat-model.md) · **Last reviewed:** 2026-12-29 (#309, per-operation rate limit)
- **Statuses:**
  - **covered**: a measure exists and is linked;
  - **accepted**: a decision of the user, with its `pendientes.md` entry;
  - **open**: it needs, or has, its own issue;
  - **n/a (future)**: it does not exist yet, and the row says what its adapter must bring.

  «covered / accepted» means the measure covers the main case and a residual part is accepted.

## Scope

The `Hexagonal` branch, as it runs in two modes (ADR 0024):

- **Realistic mode (production, Render):** profiles `demo,prod`, PostgreSQL on Neon. Users sign in only with Auth0, and the API only accepts Auth0 access tokens. `POST /api/auth/token` and `POST /api/customers` do not exist, and the H2 console is off.
- **Local mode (development, tests, the demo):** H2 in memory. There are users with a password, local JWTs (ADR 0015) and the classic sign-up (ADR 0012). It is not exposed publicly, but its risks are listed because the code ships with it.

Out of scope: Auth0's and Neon's own security, Render's and Cloudflare's infrastructure, and the developer's machine.

## Assets

| Asset | Where it lives | Why it matters |
| ----- | -------------- | -------------- |
| **A1 · Accounts and balances** | `checking_account` and transactions (Neon) | Money: an unauthorised withdrawal or transfer, or a wrong balance. |
| **A2 · Identities** | Auth0 users; local users (`users`, BCrypt); the links `sub` ↔ user | Whoever holds one acts as that customer or as the administrator. |
| **A3 · Customer personal data** | Customer (name, DNI/NIE, e-mail) in Neon | GDPR-relevant personal data. A DNI/NIE identifies a person. |
| **A4 · Secrets** | Render variables (`SPRING_DATASOURCE_*`, `APP_AUTH_AUTH0_*`, `APP_JWT_SECRET`, `APP_ALERTS_TELEGRAM_*`); GitHub secrets (`CLAUDE_CODE_OAUTH_TOKEN`, `TELEGRAM_BOT_TOKEN`, `TELEGRAM_CHAT_ID`) | They give access to everything above, or to the CI. |
| **A5 · Integrity of the code and the build** | GitHub repository, Actions, Maven and npm dependencies, the Docker image | A compromised build runs with all of the above. |
| **A6 · Event and audit trail** | Outbox table, application logs on Render | Being able to tell who did what, and to deliver what was promised. |
| **A7 · The bank's books** | General ledger (`journal_entry`, `journal_line`, Neon; #259) | What the bank owes its customers and what it earns: a wrong or leaked ledger misstates both. |

## Actors

| Actor | Can | Trust |
| ----- | --- | ----- |
| **Anonymous visitor** | See the login doors, start a sign-up, call public endpoints (`/actuator/health`, `/openapi.yaml`, `/api-docs`) | None |
| **Customer** | See and operate only on their own accounts; open another account | Authenticated by Auth0 (or a local password), authorised per account (`AccountAccess`) |
| **Administrator** | See every account; open accounts for others; regenerate an IBAN; the H2 console (local mode) | Authenticated, role `ADMIN` |
| **Attacker** | Anything an anonymous visitor can do, with many IPs; holds a stolen password or token; phishing; a compromised dependency or action | Hostile |
| **CI and its bots** | Build and test on every PR (`verify`); review with Claude (`claude-code-review`); Dependabot opens PRs | Trusted code, but third-party actions and dependencies are the supply chain (A5), and the Claude action reads text written by others (S10) |
| **Operator (repository owner)** | Configure Render, Neon, Auth0 and GitHub secrets; merge PRs | Fully trusted (out of scope as a threat) |

## Trust boundaries and flows

Four boundaries:
- **B1 · Internet ↔ the edge:** Cloudflare and Render's proxy.
- **B2 · The edge ↔ the application:** the Spring Boot container.
- **B3 · The application ↔ external services:** Auth0, Neon, Frankfurter and Telegram.
- **B4 · GitHub ↔ the CI runners.**

The simulated tax agency and the outbox consumers run inside the application process today. They are listed because a real adapter would add a boundary.

| Flow | From → to | What crosses | Authentication | Boundary |
| ---- | --------- | ------------ | -------------- | -------- |
| **F1** | Browser ↔ web (Thymeleaf, htmx) | Forms, session cookie, pages with personal data and balances | Session after an Auth0 (or local) sign-in; CSRF token on every form | B1, B2 |
| **F2** | Browser ↔ Auth0 | OIDC authorization code with PKCE, redirect back to `/login/oauth2/code/auth0` | Auth0 Universal Login | B1, B3 |
| **F3** | API client ↔ REST `/api/**` | JSON commands and views, `ProblemDetail` errors | `Authorization: Bearer`: an Auth0 access token (realistic mode) or a local JWT (local mode) | B1, B2 |
| **F4** | Application → Auth0 | OIDC discovery, JWKS (the keys of access tokens), the token endpoint | Client id and secret (`APP_AUTH_AUTH0_*`) over TLS | B3 |
| **F5** | Application ↔ Neon PostgreSQL | Every aggregate, users, links, outbox rows | `SPRING_DATASOURCE_*` credentials, `sslmode=require` | B3 |
| **F6** | Outbox relay → event consumers | Domain events, at least once | In process (no boundary today) | — |
| **F7** | Application → tax agency (simulated) | A customer's document, answered with their verified income | In process (`FakeTaxAgencyIncomeVerifier`); a real adapter would cross B3 | — |
| **F8** | Cloudflare → Render → application | `X-Forwarded-For`: the client IP that the limits count. `X-Forwarded-Proto`: HTTPS, which decides HSTS | Client IP: `ClientIpResolver` with the Cloudflare and internal ranges of `app.security.trusted-proxies` (#133). Scheme: Tomcat's remote-IP handling (`server.forward-headers-strategy=native`), with its default internal proxies | B1, B2 |
| **F9** | GitHub ↔ CI runners | Source code, third-party actions, Maven and npm packages, repository secrets | GitHub's `GITHUB_TOKEN` with per-job `permissions`; secrets absent on Dependabot PRs | B4 |
| **F10** | Application → Frankfurter (ECB exchange rates, `prod`) | A currency pair out, a rate and a date back; no customer data | None (public service, no key), TLS | B3 |
| **F11** | Application → Telegram Bot API (security alerts from `SecurityEvents` and delivery alerts from the outbox relay) | The type of a security event, how many times it was repeated and in how long, or how many events could not be delivered; no personal data (ADR 0031, ADR 0021) | The bot token, in the URL (`APP_ALERTS_TELEGRAM_BOT_TOKEN`), TLS | B3 |

```mermaid
%%{init: {"flowchart": {"curve": "stepBefore"}}}%%
flowchart TB
    subgraph B1["B1 · Internet"]
        BR["Browser"]
        AC["API client"]
        ATT["Attacker"]
    end
    subgraph EDGE["Edge"]
        CF["Cloudflare + Render proxy"]
    end
    subgraph B2["B2 · Application container (Render)"]
        WEB["Web chain<br/>WebSecurityConfig"]
        API["API chain<br/>ApiSecurityConfig"]
        HEX["Hexagon<br/>application + domain"]
        OUT["Outbox relay"]
        SEV["Security events"]
        TAX["Tax agency<br/>(simulated)"]
    end
    subgraph B3A["B3 · Identity provider"]
        A0["Auth0"]
    end
    subgraph B3D["B3 · Database"]
        DB[("Neon PostgreSQL")]
    end
    subgraph B3R["B3 · Exchange rates"]
        FX["Frankfurter<br/>(ECB rates)"]
    end
    subgraph B3T["B3 · Alerts"]
        TG["Telegram<br/>Bot API"]
    end
    subgraph B4["B4 · GitHub"]
        GH["Repository + Actions<br/>secrets, third-party actions"]
    end
    BR -- "F1 HTTPS" --> CF
    AC -- "F3 HTTPS + Bearer" --> CF
    ATT -. "any of the above" .-> CF
    CF -- "F8 client IP" --> WEB
    CF -- "F8 client IP" --> API
    BR -- "F2 OIDC + PKCE" --> A0
    WEB --> HEX
    API --> HEX
    B2 -- "F4" --> A0
    HEX -- "F5 TLS" --> DB
    OUT -- "F6 events" --> HEX
    HEX -- "F7" --> TAX
    HEX -- "F10" ---> FX
    OUT -- "F11" ----> TG
    SEV -- "F11" ----> TG
    GH -- "F9 build + image" --> HEX

    classDef node fill:#f2f2f2,stroke:#333,color:#111
    classDef store fill:#d9d9d9,stroke:#333,color:#111
    classDef hostile fill:#ffffff,stroke:#333,stroke-dasharray:4 3,color:#111
    class BR,AC,CF,WEB,API,HEX,OUT,SEV,TAX,A0,FX,TG,GH node
    class DB store
    class ATT hostile
    style B1 fill:#ffffff,stroke:#666
    style EDGE fill:#ffffff,stroke:#666
    style B2 fill:#fafafa,stroke:#333,stroke-width:2px
    style B3A fill:#ffffff,stroke:#666
    style B3D fill:#ffffff,stroke:#666
    style B3R fill:#ffffff,stroke:#666
    style B3T fill:#ffffff,stroke:#666
    style B4 fill:#ffffff,stroke:#666
```

## STRIDE per flow

Letters:
- **S** spoofing;
- **T** tampering;
- **R** repudiation;
- **I** information disclosure;
- **D** denial of service;
- **E** elevation of privilege.

### Web: F1 browser ↔ web, F2 Auth0 sign-in, F8 the edge

| # | Threat | Measure | Status | Link |
| - | ------ | ------- | ------ | ---- |
| W1 | **S** Someone signs in as a customer with a guessed or stolen password | Production has no local passwords: only Auth0, which owns the password, MFA and breach detection. In local mode, BCrypt plus an attempt limit per user + IP and per IP, with lockout | covered | ADR 0024, `ThrottledAuthenticationProvider`, `LoginAttempts`, ADR 0017 |
| W2 | **S** The OIDC flow is hijacked: an intercepted code, a forged callback, or a replayed `state`/nonce | Authorization code with PKCE, `state` and nonce from Spring Security's OAuth2 client; a fixed redirect URI `{baseUrl}/login/oauth2/code/auth0` | covered | ADR 0024, `Auth0ClientRegistration` |
| W3 | **S** An Auth0 identity is linked to someone else's local user, **the administrator included** | Linking requires that user's password once, and a linked user cannot be linked again. In the realistic mode those passwords are the only thing that protects the link (`docs/deploy/render.md`); a `prod` deployment cannot keep the public `demo` one (W16). The pending identity is honoured for 10 minutes but only dropped when read. The failure handler does not rotate the anonymous session id. There is no linking limit per session or per `sub`, only the login limits | accepted | ADR 0024, `ExternalIdentityLinking`, `PendingIdentity`; `pendientes.md` «Realistic mode», «Web login with Auth0» |
| W4 | **S** An attacker signs up with someone else's e-mail | The Auth0 sign-up needs Auth0's verified e-mail, fixed and read-only. The classic sign-up (local mode only) does not verify the e-mail | covered (production) / accepted (local) | #233, `UnverifiedEmailException`; ADR 0012 |
| W5 | **S** Session fixation, or a stolen session cookie | Spring Security changes the session id at sign-in; the cookie is `HttpOnly`, and only the cookie carries the session (`server.servlet.session.tracking-modes=cookie`, no `;jsessionid`); HTTPS with HSTS. A stolen cookie stops working after 30 minutes without activity and, even with it, 8 hours after the session was created, both decided by the server | covered | ADR 0008 (amendment), ADR 0025, `SessionLifetimeFilter` |
| W6 | **T** CSRF: another site makes the signed-in user transfer money | CSRF token on every form and htmx request, and `form-action` in the CSP. The session cookie sets no explicit `SameSite`: the token is the guard, and browsers that default to `Lax` add a second layer. The H2 console is exempt, for administrators only and off in production | covered | `WebSecurityConfig`, ADR 0025 |
| W7 | **T** XSS: injected script steals the session or acts as the user | Thymeleaf escapes by default (`th:text`; `th:utext` only on trusted bundle texts with escaped data); a CSP without `unsafe-inline` or `unsafe-eval` for scripts, with a nonce | covered | ADR 0025, `ContentSecurityPolicies`, `CspNonce`, `TemplatesCspTests` |
| W8 | **T** Clickjacking | `frame-ancestors 'self'` and `X-Frame-Options` | covered | ADR 0025 |
| W9 | **T** A spoofed `X-Forwarded-For` dodges the per-IP limits, or a spoofed `X-Forwarded-Proto` drops HSTS | **Per-IP limits:** `ClientIpResolver` trusts `X-Forwarded-For` only from the ranges of `app.security.trusted-proxies` (Cloudflare and the internal ones). **Scheme and HSTS:** Tomcat (`server.forward-headers-strategy=native`) trusts `X-Forwarded-*` only from its default internal proxies. In both cases, a client inside the internal ranges could choose its IP or scheme, but on Render clients only arrive through Cloudflare and Render's proxy | covered / accepted | `ClientIpResolver`, #133, `application.properties`; `pendientes.md` «Login attempt limit» |
| W10 | **R** A customer denies an operation, or an attack leaves no trace | Every transaction is stored with its instant. Lockouts, rejected sign-ups, failed Auth0 returns and linkings, rejected tokens and denied or forbidden operations are security events in the `security` logger, without personal data (the origin is a pseudonym); a burst of one type alerts once on Telegram | covered | ADR 0031, `SecurityEvents`, #232 |
| W11 | **I** Errors reveal internals: stack traces, exception messages, SQL | The web error pages and `ProblemDetail` show translated texts, never `getMessage()` (ArchUnit) | covered | `webAndApiNeverShowAnExceptionMessage`, #224 |
| W12 | **I** A customer sees another customer's account, or finds out whether an IBAN exists | Every query and operation checks ownership (`AccountAccess`), and another customer's account answers 404, not 403. A transfer to an unknown IBAN says it does not exist (enumeration) | covered / accepted | `AccountAccess`; ADR 0008 |
| W13 | **D** Brute force or sign-up floods; rotating IPv6 addresses | Attempt and sign-up limits per IP (IPv6 counted per /64), per user + IP, and a global sign-up cap. The counters are in memory (one instance; they reset on restart); the global cap can be filled by many IPs | covered / accepted | ADR 0017, ADR 0018, `LimitKeys` (#234); `pendientes.md` «Sign-up limit» |
| W14 | **E** A customer reaches an administrator page or action | `hasRole("ADMIN")` on `/accounts/new`, the IBAN regeneration, `/bank/**` (the general ledger, #259, and its manual entries, #260) and `/h2-console`; `application` checks `caller.admin()` again in the use cases | covered | `WebSecurityConfig`, `AccountOpeningService`, `GeneralLedgerService` |
| W15 | **D** An Auth0 outage blocks every sign-in | No fallback in production; the way back is `APP_AUTH_LOCAL=true` | accepted | `pendientes.md` «Realistic mode» |
| W16 | **S/E** A public deployment keeps the demo users' public password (`demo`, in the README), so anyone with an Auth0 account links the **administrator** to themselves (W3), or signs in as them in the local-mode rollback | With the `prod` profile, in either authentication mode, the application does not start while a configured user (`app.security.users[*]`, checked with BCrypt whatever the salt, or `APP_ADMIN_PASSWORD`) can sign in with `demo`. Render's hashes were checked on 2026-12-02: none is `demo`. Users already in the database but no longer configured are not checked | covered / accepted | #242, `DemoPasswordCheck`, `ProdProfileTests`; `pendientes.md` «Threat model» |
| W17 | **I** Any signed-in customer sees the health details (database, disk) | `management.endpoint.health.show-details=when-authorized` with `management.endpoint.health.roles=ADMIN`: only the administrator (a form sign-in or an Auth0 identity linked to them, both `ROLE_ADMIN`) sees the details. Anonymous visitors and customers only get the status | covered | #243, `application.properties`, `theHealthDetailsAreForTheAdministratorOnly` |
| W18 | **I** An unexpected failure (500), or a request Spring rejects by itself (400), is answered by the framework: Spring Boot's «Whitelabel Error Page», in English and without the bank's layout, which tells an attacker the framework and the customer nothing | Own pages `error/500` and `error/4xx`, translated and without anything of the exception, which is whole in the log. `spring.web.error.include-*=never`, because DevTools turns them on in local mode | covered | #282, `UnexpectedErrorsTests` |
| W19 | **S** On a shared computer, the next person comes in with the Auth0 session the customer left open | «Cerrar sesión» ends our session and Auth0's, also when ours had already expired (then Auth0 asks to confirm). If the customer does not sign out, or leaves without confirming, Auth0's session outlives ours for as long as the tenant says | covered (signing out) / accepted (not signing out) | #294, ADR 0024, `WebLogout` |
| W20 | **D** A crafted web amount ties up a worker thread: in scientific notation (`1E50000000` in ~12 bytes) it was expanded to a multi-million-digit integer before its magnitude was checked, and even a plain number is parsed with `new BigDecimal(text)`, which is quadratic, so a 2 MB numeric field (Tomcat's old default) took ~70 s | `CommandValidation` checks sign, round-to-zero and the maximum with `compareTo` (which does not expand the value) **before** `setScale`; the six web forms with an amount carry the same `@DecimalMin`/`@DecimalMax` bound as the REST DTOs; and `server.tomcat.max-http-form-post-size=64KB` caps the form body so a huge numeric field is never parsed. The value is rejected cheaply as a field error, never an `ArithmeticException` or a slow parse. A per-operation rate limit now caps the movements too (W21), closing the residual left open in W13 and D3 | covered | #307, `CommandValidation`, `MovementForm`/`TransferForm`/`SignUpForm`/`OpenAccountForm`/`AnotherAccountForm`/`ManualEntryForm`, `application.properties` |
| W21 | **D** Operation flooding: a signed-in user or an IP hammers the money endpoints (deposit, foreign-currency deposit, withdrawal, transfer, manual entry, account opening) to tie up workers, grow the ledger without bound or amplify a crafted amount (W20) | A per-operation sliding-window limit: 20 operations per user and 40 per IP (IPv6 counted per /64, `LimitKeys`) in the last minute, and a global cap of 200 to bound memory. Over the limit the REST endpoints answer 429 with `Retry-After` and the web forms re-render with the message, without calling the use case; each rejection is recorded as the `OPERATION_RATE_LIMITED` security event and alerted (ADR 0031). The counters are in memory (one instance; they reset on restart) and the global cap can be filled by many users or IPs | covered / accepted | #309, ADR 0037, `OperationRateLimit`, `OperationRateLimitCheck`, `OperationRateLimitGuard`, `SlidingWindowCounter`, `application.properties` |

### API: F3 API client ↔ REST, F4 application → Auth0

| # | Threat | Measure | Status | Link |
| - | ------ | ------- | ------ | ---- |
| P1 | **S** A forged or foreign token is accepted | Realistic mode: Auth0 access tokens, with their signature checked against Auth0's JWKS and their issuer and audience validated. Local mode: HS256 tokens signed with `APP_JWT_SECRET` (at least 32 bytes), issuer validated, 15-minute lifetime | covered | ADR 0024, `Auth0AccessTokens`, `Auth0ApiTokensConfig`; ADR 0015, `JwtSupport`, `AccessTokenIssuer` |
| P2 | **S** A valid Auth0 identity with no linked user calls the API | 401 with a detail that reveals nothing; a disabled user gets the same answer | covered | `UnlinkedAccessTokenException`, #197 |
| P3 | **S** A stolen local token is used until it expires; a demoted user keeps it | No revocation or deny list; 15 minutes; rotating `APP_JWT_SECRET` invalidates every token. Only in local mode: production uses Auth0 tokens | accepted (user, 2026-12-01) | ADR 0015; `pendientes.md` «JWT on the API» |
| P4 | **S** A public deployment starts without `APP_JWT_SECRET`, or with the `demo` development secret | Without the secret, a random key is used at start (fails open, with a warning). With `demo` and no secret, the public development secret applies. Production runs in realistic mode, where local tokens do not exist | accepted | `pendientes.md` «JWT on the API» |
| P5 | **T** Malformed or hostile input reaches the domain | Bean Validation on the requests (`@Valid`), records with checks in their compact constructors, domain invariants (`InvalidValueException`, `DomainException`). JPA with parameters, never SQL built from strings | covered | ADR 0028, #224, ADR 0019 |
| P6 | **T** CSRF against the API | The API chain is stateless (no session) and only accepts `Authorization: Bearer`, which a browser does not attach by itself. CSRF is disabled there on purpose | covered | `ApiSecurityConfig`, ADR 0015 |
| P7 | **R** An API action cannot be traced to its caller | Accepted operations are stored transactions; rejected tokens (`API_TOKEN_REJECTED`), missing roles (`API_ACCESS_DENIED`) and reserved operations (`OPERATION_FORBIDDEN`) leave a security event with a pseudonymous origin. Successful calls are not logged one by one | covered | ADR 0031, `ApiErrorResponses`, `ForbiddenOperationEvents`, #232 |
| P8 | **I** Errors reveal internals, or which accounts exist | `ProblemDetail` with a stable `code` and a translated text, never an exception message; another customer's account is 404 | covered | `RestExceptionHandler`, `ApiProblems`, `webAndApiNeverShowAnExceptionMessage`, `AccountAccess` |
| P9 | **I** The API answers with security headers missing | Its own CSP (`default-src 'none'; frame-ancestors 'none'`), plus Spring Security's default headers (`nosniff`, `no-store` caching) | covered | ADR 0025, `ContentSecurityPolicies.api` |
| P10 | **D** Token-endpoint brute force or sign-up floods through the API | `POST /api/auth/token` and `POST /api/customers` share the web's limits. Both exist only in local mode | covered | ADR 0017, ADR 0018 |
| P11 | **D** Auth0's keys cannot be read | 503 with `auth.unavailable`; no cached fallback beyond the decoder's own cache | accepted | `Auth0UnavailableException`, `ApiErrorResponses`; `pendientes.md` «The API with Auth0 tokens» |
| P12 | **E** A customer calls an administrator operation, or operates on someone else's account | `hasRole("ADMIN")` on `POST /api/accounts`, the IBAN regeneration and `/api/bank/**` (the general ledger, #259, 403 `error.forbidden.general-ledger`; its manual entries, #260, 403 `error.forbidden.journal-entries`); the use cases check `Caller` (`caller.admin()`, `AccountAccess`); no method security, with the checks in `application` (ArchUnit) | covered | `ApiSecurityConfig`, `AccountAccess`, `nobodyUsesMethodSecurity` |
| P13 | **I** An unexpected failure (500) in the API, or a request the firewall rejects (400), is answered with Spring Boot's JSON (`timestamp`, `status`, `error`, `path`), so clients have no stable `code` | `ApiUnexpectedErrorFilter`, first in the API chain, answers a `ProblemDetail` with `server.unexpected`, also when the failure happens before the controller; `ApiMalformedRequests`, `request.malformed`. Nothing of the exception goes out; the unexpected ones are logged whole | covered | #282, `UnexpectedErrorsTests`, `ApiUnexpectedErrorsTests`, `ApiUnexpectedErrorFilterTests` |

### Data and background work: F5 Neon, F6 outbox, F7 tax agency, F10 exchange rates, F11 alerts

| # | Threat | Measure | Status | Link |
| - | ------ | ------- | ------ | ---- |
| D1 | **S/I** The database is reached with stolen credentials, or its traffic is read | The credentials live only in Render's secrets (`SPRING_DATASOURCE_*`), never in the repository; TLS required (`sslmode=require`) | covered | ADR 0019 |
| D2 | **T** SQL injection | Spring Data JPA with parameters; schema by Flyway migrations; no SQL built from strings | covered | ADR 0019 |
| D3 | **T** Lost updates or races between two operations on one account | One fair lock around each unit of work, plus unique constraints on document, username and account number. It needs one instance: several instances would need row locks | covered (one instance) / accepted | ADR 0019; `pendientes.md` «Real persistence» |
| D4 | **I** The H2 console exposes the database | Administrators only, and off in production (`spring.h2.console.enabled=false` in `prod`) | covered | `application-prod.properties`, `WebSecurityConfig` |
| D5 | **T/R** An event is lost or delivered twice | Outbox in the same transaction as its aggregate; at-least-once delivery, five attempts spread over half an hour, failed rows kept and logged. When an event is given up the administrator is alerted (F11) and can retry it from the web (#298); a customer can neither see nor retry them, and each retry leaves an audit line with who asked for it. Consumers must be idempotent. With several instances the relay would need `SKIP LOCKED` | covered / accepted | ADR 0021, `OutboxRelay`, `OutboxRelayTests`, `FailedEventServiceTests`, `FailedEventsEndToEndTests`; `pendientes.md` «Event outbox» |
| D6 | **D** A tax agency failure aborts the withdrawal or transfer that triggered a segment review, and stops the daily review | The simulated agency never fails; the behaviour is to be decided when a real adapter exists | accepted | `FakeTaxAgencyIncomeVerifier`; `pendientes.md` «Tax agency failures» |
| D7 | **I** A real tax agency adapter would send customers' documents out of the process | Not applicable today (in process). A real adapter must define its authentication, TLS and data minimisation, and update this model | n/a (future) | ADR 0030 |
| D8 | **T** A tampered or broken answer of the exchange-rate provider (F10) sets a wrong rate | TLS, no redirects followed; a rate ≤ 0, a bad date or broken JSON is rejected as unavailable, never used; the bank's margin and the quote's lock are applied in the domain. A plausible but wrong rate from the provider itself is trusted (ECB data). The response body size is not limited | covered / accepted | ADR 0032, `FrankfurterExchangeRateProvider`; `pendientes.md` «Exchange rates» |
| D9 | **D** The exchange-rate provider is down or slow | 5-second timeout, outside any unit of work (the global lock is not held); quoting answers 503 / a clear message and everything else keeps working, accepting issued quotes included | covered | ADR 0032, `ExchangeRateRestExceptionHandler` |
| D11 | **T/R** The general ledger misses or doubles a movement, so the books no longer match the accounts | Each entry comes from an event in the outbox (at least once) and its source is unique (`existsFor` plus a unique index), so a second delivery books nothing; every entry balances (R38) and is checked again when it is read; the summary shows customer deposits next to the accounts' balances (`reconciled`). A delivery that fails five times leaves a visible reconciliation difference, is listed on the same page and can be retried there (#298) | covered / accepted | ADR 0033, R38, R42, `GeneralLedgerIntegrationTests`; `pendientes.md` «General ledger» |
| D12 | **T/R** The administrator misstates the books with manual entries, or denies having posted one | Manual entries are append-only: never edited or deleted, corrected only by a reversal (R44); each one stores who posted it and why, and the service logs it; they can never touch customer deposits, so the reconciliation with the accounts (R42) holds whatever is posted (R43). One administrator acts alone: no four-eyes approval | covered / accepted | ADR 0034, R43, R44, `ManualJournalEntriesEndToEndTests` |
| D13 | **T** A wrong rate from the exchange-rate provider (F10) is booked by a revaluation and misstates the foreign-currency position and the unrealized FX result | The rate is validated as in D8 before any booking; a revaluation stores its rate and date, so it can be traced; each revaluation brings the booked value to that day's rate whatever happened before, so the next one corrects a wrong rate; nothing is booked if the provider cannot answer (R46); revaluations never touch customer deposits (R42) | covered / accepted | ADR 0035, R45, R46, `FxRevaluationEndToEndTests` |
| D10 | **T** Two simultaneous accepts redeem one quote twice | Optimistic lock (`@Version`) on `currency_quote`; the loser gets `QuoteAlreadyRedeemedException` and its unit of work rolls back | covered | ADR 0032, R36, `JpaCurrencyQuoteRepositoryTests` |
| D14 | **T** A use case fails half-way and leaves the money moved on one side only, an event of something that did not happen, or a customer who can neither sign in nor sign up again | One transaction per unit of work: if it fails, everything it saved is rolled back, the outbox rows included. The sign-up puts the customer, the user and the Auth0 link in the same one (#285) | covered | ADR 0019, ADR 0021, `TransactionalUnitOfWorkTests`, `OutboxDomainEventPublisherTests`, `SignUpAtomicityTests` |
| D15 | **R/D** Telegram (F11) is down, slow or rejects the message, so an alert is lost, or delays the request or the delivery that caused it | The alert is sent asynchronously with a 5-second timeout, and its failure never reaches the caller: it only leaves a warning, without the URL, which carries the token. A security event is already in the `security` logger, and an undelivered event stays on the ledger page. A lost alert is not retried | covered / accepted | ADR 0031, `TelegramBot` (asynchronous sending and timeout, not covered by a test), `TelegramSecurityAlertsTests`, `TelegramDeliveryAlertsTests`, `SecurityEventsTests`; `pendientes.md` «Threat model» |

### Supply chain and CI: F9

| # | Threat | Measure | Status | Link |
| - | ------ | ------- | ------ | ---- |
| S1 | **T** A third-party action is moved to malicious code (a moved tag or branch) | Every `uses:` is pinned by full commit SHA with its version, and a guard fails the CI otherwise | covered | #230, `scripts/check-pinned-actions.mjs` |
| S2 | **T** A vulnerable or compromised dependency | Dependabot every Monday (Maven and Actions), merged with the user's "yes"; `dependency-review` fails a PR that adds a high or critical vulnerability; static analysis with Find Security Bugs; every month `security-watch` checks every dependency against OSV, transitive ones included | covered | #204, ADR 0020, #205, `scripts/security-watch.mjs` |
| S3 | **I** A pull request leaks repository secrets | Per-job `permissions` (read-only by default); secrets are not given to Dependabot's PRs, and `claude-code-review` skips them. The job that runs Claude on a PR has a read-only token and no app token (#287) | covered | `.github/workflows/*.yml` |
| S4 | **E** Text that mentions `@claude` runs the agent with write access (prompt injection from an issue, a PR comment or a review) | No workflow runs on a mention: `claude.yml` was removed. It had never started Claude, and it would have had the app's write token, `auto` mode and the repository's permissions | covered | #291, ADR 0001 |
| S8 | **T/I** Script injection in the CI: a GitHub expression (`${{ github.ref_name }}`, an issue title, a PR body) written inside a `run:` script, which GitHub expands before the shell reads it; the Telegram step holds the Telegram secrets | No `run:` contains a `${{ }}` expression: values reach the script through `env:` or GitHub's default variables (`$GITHUB_REF_NAME`…), quoted, so the shell reads them as text. `check-workflow-expressions.mjs`, a step of the `verify` job, fails a PR that adds one | covered | #244, `ci.yml` (Telegram step), `scripts/check-workflow-expressions.mjs` |
| S9 | **T/E** Text published by others (an advisory, an OWASP commit, an issue) tells the scheduled `security-watch` session what to do (prompt injection) | The script only collects titles, identifiers and links. The skill treats external text as data, may only write issues and comments, and never commits or implements: the user approves every plan. These are instructions to the agent, not a technical barrier: the session has the user's access to the repository | accepted | `.claude/skills/security-watch/SKILL.md` |
| S10 | **T/E** The text of a pull request (code, description, names) tells the automatic reviewer what to do (prompt injection) | Claude only reads: its job has `contents: read` and `pull-requests: read` and no `id-token`; `--restricted` and `dontAsk` leave it the files of the repository and `gh pr view`/`gh pr diff`, without the repository's own permissions or hooks, so the PR's code is never run next to the Claude token. It returns data, and another job without a model checks it, defuses its `@` mentions and publishes it. The action refuses authors without write access. It could still get a favourable review: `revisor-ddd` and the person who asks for the merge are the other checks | covered / accepted | #287, `claude-code-review.yml`, `scripts/publish-claude-review.mjs`; `pendientes.md` «Automatic review» |
| S5 | **T** Swagger UI loaded from a CDN is altered | A pinned version with SRI hashes, and its own CSP. It still runs a third-party script in the web origin | accepted | #111, ADR 0025, `static/api-docs/index.html`; `pendientes.md` «Swagger UI» |
| S6 | **T** Code copied by hand (Motion, Sora) or tools pinned in `ci.yml` miss security updates | Updated by hand; Dependabot does not see them. `security-watch` checks Motion, Swagger UI and the CI tools against OSV every month; Sora is only a font | accepted | `pendientes.md` «Dependabot», `scripts/security-watch.mjs` |
| S7 | **T** The Docker base images change under the build | Floating tags (`maven:3.9-eclipse-temurin-21`, `eclipse-temurin:21-jre`) that pull the latest patch on every build | accepted (#204 decision) | `Dockerfile`, `decisiones.md` «Dependency updates» |

## Accepted risks

Each one is a decision, with its reason. The entries in `docs/ia/pendientes.md` keep the operational detail.

| Risk | Rows | Why it is accepted | Decided |
| ---- | ---- | ------------------ | ------- |
| **Login and sign-up counters in memory:** they reset on restart and are not shared between instances. A network behind one IP (NAT), or one IPv6 /64, shares a quota | W13, P10 | Render runs one instance. A shared store (database or Redis) would add load and a dependency for a small gain | User, 2026-12-01 (#231); ADR 0017, ADR 0018 |
| **Local JWTs without revocation** (15 min) | P3, P4 | They exist only in local mode; production uses Auth0 tokens, which Auth0 manages | User, 2026-12-01 (#231); ADR 0015 |
| **Classic sign-up without e-mail verification** | W4 | Local mode only; the Auth0 sign-up of production requires a verified e-mail (#233) | ADR 0012 |
| **IBAN existence can be probed with a transfer** | W12 | A transfer must say that the target does not exist. Transfers are authenticated and the account is the customer's own | ADR 0008 |
| **The global sign-up cap can be filled by someone with many IPs;** the map of failed sign-ups has no cap on the number of IPs | W13 | The cap keeps the memory of the limit bounded, and the worst case is one hour without sign-ups. The failures map is pruned, and each failure needs a taken username or an existing document | ADR 0018 |
| **One instance:** the unit-of-work lock, the outbox relay and the HTTP sessions in memory | D3, D5 | The free Render plan runs one instance. Scaling out needs row locks, `SKIP LOCKED` and a shared session store, all listed | ADR 0019, ADR 0021; `pendientes.md` «Realistic mode» |
| **Auth0 is a single point of failure for sign-in** | W15, P11 | Managed identity is the point of the realistic mode; the way back is `APP_AUTH_LOCAL=true` | ADR 0024 |
| **Whoever knows a configured user's password, the administrator included, can link it to their Auth0 identity once** | W3 | The password is the proof of ownership, and linked users cannot be relinked. Unlinking does not exist yet. The public `demo` password is refused in `prod` (W16, #242), so the operator's own passwords are what remains | ADR 0024, `docs/deploy/render.md` |
| **Auth0 Management API with tenant-wide `*:current_user*` scopes** | — (Auth0's tenant) | It is Auth0's tenant policy and cannot be set per application; hardening it is a tenant-wide change for later | `pendientes.md` «Realistic mode» |
| **The scheduled `security-watch` session reads text written by others** | S9 | It only opens issues and plans that the user approves, and never commits; its limits are instructions, not permissions. Restricting the session's access is the alternative | `decisiones.md` «Security watch» |
| **Swagger UI from jsDelivr** | S5 | Pinned version, SRI and its own CSP; serving it from a WebJar is the documented alternative | #111, ADR 0025 |
| **Hand-copied libraries, tools pinned in `ci.yml`, floating Docker tags** | S6, S7 | Few, and visible; the Docker tags already bring the latest Java 21 and Maven 3.9 patches | #204 |
| **A tax agency failure aborts the operation that triggered a review** | D6 | The agency is simulated and never fails; decided when a real adapter exists | #98 review |

## Not applicable

- **Server-side request forgery (part of A01:2025).** No outbound call goes to a host that a user can choose, and the two clients of the project (the JDK `HttpClient` of F10 and F11) do not follow redirects. There are three destinations: Auth0, at URLs fixed by configuration (`APP_AUTH_AUTH0_*`), called by Spring Security; Frankfurter (F10), whose base URL is configuration (`app.exchange-rates.base-url`) and where only the currency codes vary; and Telegram (F11), a constant in `TelegramSecurityAlerts`.
- **File uploads.** Nothing accepts files; multipart is disabled (`spring.servlet.multipart.enabled=false`, #113).
- **Deserialisation of untrusted types.** Jackson binds JSON to records and enums, with no polymorphic typing (`@JsonTypeInfo` or default typing is not used). There is no Java serialisation of request data.
- **XML external entities (XXE).** The application parses no XML.
- **Payment card data.** There are no cards: only account balances and transfers between accounts of the same bank.

## OWASP Top 10:2025 map

The categories of the [2025 edition](https://owasp.org/Top10/2025/). Documents, code comments and issues from before 2026-12-28 cite the 2021 numbers: the second column translates them.

| 2025 | In 2021 | Where |
| ---- | ------- | ----- |
| A01 Broken access control | A01, and A10 (server-side request forgery) | W12, W14, W17, P12; request forgery is not applicable (above) |
| A02 Security misconfiguration | A05 | W8, W9, W16, W17, D4, P9 |
| A03 Software supply chain failures | A06 (vulnerable and outdated components), widened | S1, S2, S6, S7, S8 |
| A04 Cryptographic failures | A02 | W5, P1, D1 |
| A05 Injection | A03 | W7, P5, D2, S9 |
| A06 Insecure design | A04 | This model (ADR 0030); accepted risks argued above |
| A07 Authentication failures | A07 | W1-W5, W16, W19, P1-P4 |
| A08 Software or data integrity failures | A08 | S1, S4, S5, S8, D5 |
| A09 Security logging and alerting failures | A09 | W10, P7, D15 (ADR 0031) |
| A10 Mishandling of exceptional conditions | New | Error answers: W11, W18, P8, P13. Failing open: P4. A failure half-way: D5, D14. An external service down or answering wrongly: W15, P11, D6, D8, D9, D13, D15 |

## Open threats

None at the moment: #282 closed W18 and P13, the last open rows.

New open threats get their own issue, created with the user's "yes".
