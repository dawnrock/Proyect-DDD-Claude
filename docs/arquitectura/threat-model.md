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
