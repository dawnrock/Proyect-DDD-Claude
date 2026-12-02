# Threat model

- **Issue:** #231 (OWASP A04) · **Decision:** [ADR 0030](../adr/0030-threat-model.md) · **Last reviewed:** 2026-12-02
- **Statuses:** **covered** (a measure exists and is linked), **accepted** (a decision of the user, with its `pendientes.md` entry) and **open** (it needs, or has, its own issue).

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
| **A4 · Secrets** | Render variables (`SPRING_DATASOURCE_*`, `APP_AUTH_AUTH0_*`, `APP_JWT_SECRET`); GitHub secrets (`CLAUDE_CODE_OAUTH_TOKEN`, `TELEGRAM_BOT_TOKEN`, `TELEGRAM_CHAT_ID`) | They give access to everything above, or to the CI. |
| **A5 · Integrity of the code and the build** | GitHub repository, Actions, Maven and npm dependencies, the Docker image | A compromised build runs with all of the above. |
| **A6 · Event and audit trail** | Outbox table, application logs on Render | Being able to tell who did what, and to deliver what was promised. |

## Actors

| Actor | Can | Trust |
| ----- | --- | ----- |
| **Anonymous visitor** | See the login doors, start a sign-up, call public endpoints (`/actuator/health`, `/openapi.yaml`, `/api-docs`) | None |
| **Customer** | See and operate only on their own accounts; open another account | Authenticated by Auth0 (or a local password), authorised per account (`AccountAccess`) |
| **Administrator** | See every account; open accounts for others; regenerate an IBAN; the H2 console (local mode) | Authenticated, role `ADMIN` |
| **Attacker** | Anything an anonymous visitor can do, with many IPs; holds a stolen password or token; phishing; a compromised dependency or action | Hostile |
| **CI and its bots** | Build and test on every PR (`verify`); review with Claude (`claude-code-review`); Dependabot opens PRs | Trusted code, but third-party actions and dependencies are the supply chain (A5) |
| **Operator (repository owner)** | Configure Render, Neon, Auth0 and GitHub secrets; merge PRs | Fully trusted (out of scope as a threat) |

## Trust boundaries and flows

Four boundaries:
- **B1 · Internet ↔ the edge:** Cloudflare and Render's proxy.
- **B2 · The edge ↔ the application:** the Spring Boot container.
- **B3 · The application ↔ managed services:** Auth0 and Neon, drawn as two boxes.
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
| **F8** | Cloudflare → Render → application | `X-Forwarded-For` and `X-Forwarded-Proto`: the client IP that the limits count, and HTTPS for HSTS | The trusted proxy ranges (`app.security.trusted-proxies`, #133) | B1, B2 |
| **F9** | GitHub ↔ CI runners | Source code, third-party actions, Maven and npm packages, repository secrets | GitHub's `GITHUB_TOKEN` with per-job `permissions`; secrets absent on Dependabot PRs | B4 |

```mermaid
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
        TAX["Tax agency<br/>(simulated)"]
    end
    subgraph B3A["B3 · Identity provider"]
        A0["Auth0"]
    end
    subgraph B3D["B3 · Database"]
        DB[("Neon PostgreSQL")]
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
    WEB -- "F4 token, JWKS" --> A0
    API -- "F4 JWKS" --> A0
    HEX -- "F5 TLS" --> DB
    OUT -- "F6 events" --> HEX
    HEX -- "F7" --> TAX
    GH -- "F9 build + image" --> HEX

    classDef node fill:#f2f2f2,stroke:#333,color:#111
    classDef store fill:#d9d9d9,stroke:#333,color:#111
    classDef hostile fill:#ffffff,stroke:#333,stroke-dasharray:4 3,color:#111
    class BR,AC,CF,WEB,API,HEX,OUT,TAX,A0,GH node
    class DB store
    class ATT hostile
    style B1 fill:#ffffff,stroke:#666
    style EDGE fill:#ffffff,stroke:#666
    style B2 fill:#fafafa,stroke:#333,stroke-width:2px
    style B3A fill:#ffffff,stroke:#666
    style B3D fill:#ffffff,stroke:#666
    style B4 fill:#ffffff,stroke:#666
```
