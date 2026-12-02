# 0030 · A threat model for the application

- **Status:** accepted · 2026-12-02
- **Issue:** #231 (second of the OWASP security series: #230 actions pinned by SHA, #232 security events) · **Related:** [ADR 0008](0008-spring-security.md), [0012](0012-customer-self-sign-up.md), [0015](0015-jwt-bearer-api.md), [0017](0017-login-attempt-limit.md), [0018](0018-sign-up-limit.md), [0019](0019-real-persistence.md), [0021](0021-domain-event-outbox.md), [0024](0024-oauth2-oidc-auth0.md), [0025](0025-security-headers.md)

## Context

OWASP A04 (insecure design) asks for evidence that security was designed, not only added. The project had the pieces: seven ADRs with security decisions and a list of accepted risks in `docs/ia/pendientes.md`. It had no single place that said:

- what is protected and from whom;
- where trust changes;
- which measure answers which threat;
- what is left open on purpose.

Without that place, a reviewer cannot tell a covered threat from a forgotten one, and the project cannot be checked against ASVS level 1.

## Decision

- **One threat model** in [`docs/arquitectura/threat-model.md`](../arquitectura/threat-model.md), in English, short on purpose. It contains:
  - the assets and actors;
  - the trust boundaries and flows, with a grayscale data-flow diagram;
  - the STRIDE threats of each flow;
  - the accepted risks;
  - what does not apply;
  - a map of the OWASP Top 10.
- **Every threat has a status:**
  - **covered**: the row links the measure, as an ADR, a class or an ArchUnit rule;
  - **accepted**: the row links the user's decision and its `pendientes.md` entry;
  - **open**: it has, or is proposed for, its own issue.

  The model links to ADRs instead of repeating them.
- **Keeping it current:** a pull request that changes any of these updates the model in the same PR:
  - authentication or authorisation;
  - an external call;
  - a secret;
  - a trust boundary;
  - a security limit.

  An accepted risk that is fixed moves to **covered**.
- **Open threats are not fixed here.** Each becomes its own issue, created with the user's "yes".

## Alternatives

- **No model, keep the ADRs:** the gaps stay invisible, and A04 has no evidence. Discarded.
- **A tool such as OWASP Threat Dragon or pytm:** it adds a dependency and a file format for a project this size. A Markdown model with a Mermaid diagram is reviewed in the same pull request as the code. Discarded for now.
- **A full ASVS review straight away:** it is larger, and it needs the model first to know where to look. It is left for later.

## Consequences

- Security decisions have one entry point. The ADRs keep the detail.
- Accepted risks are argued in one place, with the user's decision and date.
- **The model can go stale** if a security PR forgets it. The rule above is the guard. Adding it to `implement-plan`'s checklist would change `.claude/`, which needs the user's approval, so it was offered, not done.
