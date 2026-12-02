# Plan: Threat model (OWASP A04)

- **Issue:** [#231](https://github.com/dawnrock/Proyect-DDD-Claude/issues/231)
- **Type:** feature (docs)
- **Phase:** 2 · Hexagonal architecture
- **Base branch:** `Hexagonal`
- **Date:** 2026-12-02
- **Status:** done
- **Total estimate:** ~70 min (8 tasks, T8 from the review)

## Goal

Cover OWASP A04 (insecure design) with a short threat model in English, `docs/arquitectura/threat-model.md`. A new ADR 0030 links to it. The model gathers what is spread today across nine ADRs (0008, 0012, 0015, 0017, 0018, 0019, 0021, 0024, 0025) and `docs/ia/pendientes.md`:

- what we protect (assets) and from whom (actors);
- where trust changes (boundaries and flows);
- for each flow, the STRIDE threats with the measure that covers them, or marked **open** or **accepted**;
- why some OWASP categories do not apply.

It is also the starting point for a later review against ASVS level 1. No code changes.

### Out of scope

- Fixing any threat found open. Each one gets its own issue, created **only with the user's "yes"** (it is an outward action).
- An ASVS level 1 review (a later step the model makes possible).
- #232 (security events and alerts). The model marks repudiation and monitoring gaps as open and points to it.

## Context

| Layer / package | File | Change |
| --------------- | ---- | ------ |
| docs | `docs/arquitectura/threat-model.md` (new) | The model: scope, assets, actors, trust boundaries, data-flow diagram, STRIDE per flow, accepted risks, not applicable, OWASP Top 10 map. |
| docs | `docs/adr/0030-threat-model.md` (new), `docs/adr/README.md` | The decision to keep a threat model, how it is maintained (a security PR updates it), and the index row. |
| docs | `docs/arquitectura/fase-2-hexagonal.md` | A link to the model. |
| docs | `docs/ia/pendientes.md` | Each accepted security risk points to its row in the model. |
| docs | `docs/ia/decisiones.md`, `estado-del-proyecto.md`, `historial.md` | Status. |

Sources the model must reflect, each measure linked to its ADR, class or ArchUnit rule:

- **Web:**
  - Spring Security with two chains: `WebSecurityConfig` and `ApiSecurityConfig` (ADR 0008).
  - Auth0 OIDC with PKCE and identity linking (ADR 0024).
  - CSRF, CSP and security headers (ADR 0025).
  - Login attempt limit (`LoginAttempts`, ADR 0017) and sign-up limit (`SignUpLimit`, ADR 0018), keyed by IP and by /64 (`LimitKeys`, #234).
  - Client IP behind Cloudflare: `ClientIpResolver` and trusted proxies (#133).
  - Auth0 sign-up only with a verified e-mail (#233).
- **API:**
  - Local JWT, only in local mode (ADR 0015).
  - Auth0 access tokens in production (ADR 0024).
  - Authorization by role and ownership (`Caller`).
  - Bean Validation and domain invariants.
  - `ProblemDetail` without exception messages (ArchUnit, #224).
- **Data:**
  - Neon PostgreSQL through `SPRING_DATASOURCE_*` (ADR 0019).
  - The H2 console for administrators only.
  - The outbox relay (ADR 0021).
  - The simulated tax agency (`adapter.out.taxagency`).
- **Supply chain:**
  - Dependabot and dependency review (#204).
  - Static analysis with Find Security Bugs (ADR 0020, #205).
  - Actions pinned by SHA (#230).
  - `claude-code-review` without secrets on Dependabot pull requests.
- **Accepted risks** already decided (user, 2026-12-01):
  - in-memory counters, which are lost on restart (one Render instance);
  - local JWTs without revocation (local mode only);
  - plus the other accepted items of `pendientes.md`: no e-mail verification in the classic sign-up (local mode only), Swagger UI loaded from jsDelivr, the H2 console, and the outbox with one instance.

Technical decisions:

- **Format:**
  - Markdown tables, one per flow: *threat (STRIDE letter) · measure · status (covered / open / accepted) · link*.
  - The DFD is a Mermaid `flowchart` in grayscale, with trust boundaries as `subgraph`s. It follows the style of the existing diagrams (`fase-1-capas.md`) and the user's rule (no colours).
  - The model is short on purpose: it links to ADRs instead of repeating them.
- **Maintenance:** ADR 0030 states that a PR that changes authentication, authorisation, an external call, a secret or a trust boundary updates the model. `implement-plan`'s checklist is **not** changed, because `.claude/` needs the user's approval. It is suggested in the report instead.
- **Accuracy:** every class, ADR and file the model names is checked to exist (`grep`/`ls`) before committing, so that the model does not cite things that are not there.

## Tasks

### [x] T1 — ADR 0030 and the model's skeleton: scope, assets, actors (~10 min)

- **Layer:** docs
- **Files:** `docs/adr/0030-threat-model.md`, `docs/adr/README.md`, `docs/arquitectura/threat-model.md`
- **Depends on:** —
- **What to do:**
  1. Write ADR 0030: the context (A04, decisions spread across ADRs), the decision (one model, its place, when a PR must update it) and its consequences.
  2. Create the model's skeleton:
     - scope: the `Hexagonal` branch as deployed on Render, in the realistic mode (Auth0 only) and in the local mode;
     - assets: accounts and balances, identities, customer personal data (DNI/NIE, e-mail), secrets, audit trail;
     - actors: anonymous visitor, customer, administrator, attacker, and the CI and its bots.
  3. Add the ADR index row.
- **Acceptance criteria:**
  - [x] The ADR and the skeleton exist, and the index links ADR 0030.

### [x] T2 — Trust boundaries, flows and the data-flow diagram (~10 min)

- **Layer:** docs
- **Files:** `docs/arquitectura/threat-model.md`
- **Depends on:** T1
- **What to do:**
  1. Write the table of flows, each with what crosses it and how it is authenticated:
     - F1 browser ↔ web;
     - F2 browser ↔ Auth0 (OIDC + PKCE);
     - F3 API client ↔ REST;
     - F4 app ↔ Auth0 (JWKS, userinfo);
     - F5 Render ↔ Neon;
     - F6 outbox relay → consumers;
     - F7 app → simulated tax agency;
     - F8 Cloudflare → Render (client IP);
     - F9 CI ↔ GitHub, its secrets and third-party actions.
  2. Draw the Mermaid DFD in grayscale, with the boundaries as subgraphs.
  3. **Show the rendered diagram to the user before committing** (a PNG rendered locally).
- **Acceptance criteria:**
  - [x] Each flow names its boundary and authentication.
  - [x] The user saw the diagram and approved it before the commit.

### [x] T3 — STRIDE: web flows (F1, F2, F8) (~10 min)

- **Layer:** docs
- **Files:** `docs/arquitectura/threat-model.md`
- **Depends on:** T2
- **What to do:**
  1. Fill the STRIDE rows of the web flows. The topics to cover:
     - spoofing: login, Auth0 linking, session fixation;
     - tampering: CSRF, CSP;
     - repudiation: logs;
     - information disclosure: error pages, H2 console;
     - denial of service: attempt and sign-up limits, IPv6 /64;
     - elevation of privilege: role checks, the `Caller` ownership.
  2. Link each measure to its ADR, class or test.
- **Acceptance criteria:**
  - [x] Each row has a status and a link.

### [x] T4 — STRIDE: API flows (F3, F4) (~10 min)

- **Layer:** docs
- **Files:** `docs/arquitectura/threat-model.md`
- **Depends on:** T3
- **What to do:**
  1. Fill the STRIDE rows of the API flows:
     - local JWT versus Auth0 tokens (issuer, audience, expiry);
     - no revocation (accepted, local mode only);
     - authorisation per operation;
     - validation and domain invariants;
     - `ProblemDetail` with no internal details;
     - rate limits;
     - the sign-up endpoint in local mode only.
- **Acceptance criteria:**
  - [x] Each row has a status and a link.

### [x] T5 — STRIDE: data, background and supply chain (F5, F6, F7, F9) (~10 min)

- **Layer:** docs
- **Files:** `docs/arquitectura/threat-model.md`
- **Depends on:** T4
- **What to do:**
  1. Fill the STRIDE rows of the remaining flows:
     - database credentials and TLS to Neon, JPA with no string-built SQL, Flyway;
     - the outbox: at-least-once delivery, idempotent consumers, one instance;
     - tax agency failures (`pendientes.md`);
     - CI secrets, SHA-pinned actions, Dependabot, dependency review, Find Security Bugs;
     - Swagger UI from jsDelivr with SRI.
- **Acceptance criteria:**
  - [x] Each row has a status and a link.

### [x] T6 — Accepted risks, not applicable and OWASP Top 10 map (~5 min)

- **Layer:** docs
- **Files:** `docs/arquitectura/threat-model.md`
- **Depends on:** T5
- **What to do:**
  1. Write the table of accepted risks. Each one has its reason, the user's decision and date, and its `pendientes.md` entry. At least:
     - the in-memory counters;
     - JWT revocation;
     - no e-mail verification in the classic sign-up;
     - the outbox with one instance;
     - Swagger UI from jsDelivr;
     - the H2 console.
  2. Write the "not applicable" section, for example:
     - A10 SSRF: the app only calls fixed Auth0 URLs;
     - file upload and deserialisation of untrusted types: neither exists.
  3. Write a one-line-per-category OWASP Top 10 map, pointing to the model's rows.
  4. List the **open** threats found. They are proposed to the user as new issues, never created without their "yes".
- **Acceptance criteria:**
  - [x] Every accepted security risk of `pendientes.md` appears with its decision.
  - [x] Every class, ADR and file named in the model exists (checked with a small `grep`/`ls` loop).

### [x] T7 — Links and project status (~5 min)

- **Layer:** docs
- **Files:** `docs/arquitectura/fase-2-hexagonal.md`, `docs/ia/pendientes.md`, `decisiones.md`, `estado-del-proyecto.md`, `historial.md`
- **Depends on:** T6
- **What to do:**
  1. Link the model from `fase-2-hexagonal.md`.
  2. In `pendientes.md`, point the accepted security risks to the model.
  3. In `decisiones.md`, record that a security-relevant PR updates the model (ADR 0030).
  4. Update the status (#231 done, next #232) and add the history row.
- **Acceptance criteria:**
  - [x] Status, decisions, pending items and history are updated.

### [x] T8 — Review fixes (~10 min)

- **Layer:** docs
- **Files:** `docs/arquitectura/threat-model.md`, `docs/adr/0030-threat-model.md`, `docs/ia/pendientes.md`, `historial.md`, `estado-del-proyecto.md`
- **Depends on:** T7
- **What to do:** fix the findings of the `revisor-ddd` review, each one checked against the code first.
  1. **W3:** the administrator can be linked, and the protection depends on the operator's hashes (`docs/deploy/render.md`). The row also lists the residual limits of the pending identity.
  2. **New open threats:**
     - **W16:** a public deployment keeping the demo users' public password, which would give away the administrator;
     - **W17:** the health details are visible to any signed-in user;
     - **S8:** script injection in the CI's Telegram step.

     They are proposed as issues, created only with the user's "yes".
  3. **W9 and F8:** `trusted-proxies` only governs the client IP for the limits. The scheme and HSTS come from Tomcat's native forwarded-header handling.
  4. **S4:** the workflow token is read-only, but the action gets its own app token through OIDC. The row now lists all its triggers.
  5. **Statuses and counts:** the status legend now includes «n/a (future)» and «covered / accepted». The Auth0 Management API risk no longer points to W2. The ADR counts nine security ADRs.
- **Acceptance criteria:**
  - [x] Each finding fixed or recorded, and every new claim checked in the code: `render.md` §1, `ci.yml:98`, `application.properties:29`.

## Global acceptance criteria

**Specific:**

- [x] The threat model covers assets, trust boundaries and the STRIDE of the main flows, and every measure links its ADR or class.
- [x] Every accepted risk of `pendientes.md` appears in the model, with its decision.
- [x] The diagram is grayscale and was shown to the user before its commit (approved on 2026-12-02).
- [ ] The user reviews the model in the PR: the PR is not merged without their "yes".

**Fixed:**

- [x] All tasks and their criteria are checked.
- [x] `./mvnw verify` ends in `BUILD SUCCESS` (JUnit + ArchUnit). Docs only, run once at the end.
- [x] `./mvnw spring-boot:run` starts and `GET /actuator/health` returns `{"status":"UP"}` (unchanged: no code).
- [x] The phase architecture is respected (hexagonal: dependencies point to the hexagon), verified by ArchUnit (no code change).
- [x] The domain only depends on the JDK (rule D1, which also rejects Lombok; ADR 0009 and 0026), verified by ArchUnit.
- [x] New tests follow `src/test/CLAUDE.md` (n/a: no tests).
- [x] No dependencies added beyond the planned ones (or justified in an ADR). The diagram is only rendered locally to show it, with `npx`, and nothing is added to the project.
- [x] If the API changes: … (n/a).
- [x] Any new business term is in `docs/dominio/glosario.md` (n/a: security terms are not business terms).
- [x] Documentation written or changed by this plan is in English.
- [x] Project status updated: issue status and next step in `docs/ia/estado-del-proyecto.md` (kept short), new decisions in `decisiones.md`, pending items in `pendientes.md` and a row in `historial.md`.

## Risks and open questions

- **The model can go stale.** ADR 0030 asks security PRs to update it. Making that a step of `implement-plan` would change `.claude/`, which needs the user's approval: it is offered, not done.
- **The open threats found** become proposed issues, which need the user's "yes". Likely candidates, to be confirmed while writing:
  - no security event log or alerting (#232 already covers it);
  - tax agency failures aborting operations (`pendientes.md`).
- **Mermaid rendering** on GitHub is the source of truth. The local PNG is only for the review.
