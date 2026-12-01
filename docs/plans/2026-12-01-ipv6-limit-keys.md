# Plan: Per-IP limits that count IPv6 by its /64 prefix

- **Issue:** [#234](https://github.com/dawnrock/Proyect-DDD-Claude/issues/234)
- **Type:** fix
- **Phase:** 2 · Hexagonal architecture
- **Base branch:** `Hexagonal`
- **Date:** 2026-12-01
- **Status:** in progress
- **Total estimate:** ~35 min (5 tasks)

## Goal

The per-IP limits key their counters on the full client address: `LoginAttempts` (ADR 0017: 10 failures per IP, 3 per user + IP) and `SignUpLimit` (ADR 0018: 3 sign-ups per IP, 10 failures per IP). An IPv6 client usually owns a whole /64, so it can rotate addresses inside it and never reach `max-per-ip`. **Current:** two addresses of the same /64 have separate counters. **Expected:** they share one; IPv4 addresses (and IPv4-mapped IPv6 addresses) count exactly as today. In production this matters for the sign-up limit, the only one on the Auth0 path (#199); the login limit only runs in local mode.

### Out of scope

- Persisting the counters or sharing them between instances (accepted risk, reasoned in the threat model, #231).
- Logs: they keep the full client address (`ThrottledAuthenticationProvider`), which is what an operator needs to see.
- `ClientIpResolver`: it still returns the real client address; only the limits group it.

## Context

| Layer / package | File | Change |
| --------------- | ---- | ------ |
| `adapter.in` | `src/main/java/com/dawnrock/ddd/adapter/in/LimitKeys.java` (new) | `LimitKeys.of(ip)`: IPv4 as is, IPv4-mapped IPv6 as IPv4, other IPv6 reduced to its /64 prefix (`2001:db8:1:2::/64`); anything that is not an IP literal, unchanged. Parsed only after `ClientIpResolver.isIpLiteral`, so it never asks the DNS |
| `adapter.in` | `LoginAttempts.java` | Every public method keys the per-IP and the user + IP counters on `LimitKeys.of(ip)` |
| `adapter.in` | `SignUpLimit.java` | Every public method keys the sign-up and failure counters on `LimitKeys.of(ip)` |
| `docs` | ADR 0017 and 0018, `docs/ia/*` | Amendments; the IPv6 notes leave `pendientes.md` |

Grouping inside the two limits (not in each caller) covers every caller at once: the web login (`ClientIpAuthenticationDetailsSource`), identity linking (`ExternalIdentityLinking`), the web and REST sign-ups (`SignUpController`, `CustomerController`, `CustomerRegistration`).

## Tasks

### [x] T1 — The limit key of an address (~10 min)

- **Layer:** adapter.in
- **Files:** `adapter/in/LimitKeys.java`, `LimitKeysTests.java`
- **Depends on:** —
- **What to do:**
  1. Test first (parameterized): an IPv4 stays as is; two IPv6 addresses of the same /64 give the same key, of different /64 different keys; compressed and expanded forms of one address give the same key; `::ffff:203.0.113.5` gives `203.0.113.5`; a non-literal value (a host name, garbage) comes back unchanged and is never resolved.
  2. Implement with `InetAddress.getByName` only for values that pass `ClientIpResolver.isIpLiteral`.
- **Acceptance criteria:**
  - [x] `LimitKeysTests` green; red first because the class does not exist.

### [x] T2 — Login attempts count IPv6 by /64 (~5 min)

- **Layer:** adapter.in
- **Files:** `LoginAttempts.java`, `LoginAttemptsTests.java`
- **Depends on:** T1
- **What to do:**
  1. Test first: 10 failures spread over addresses of one /64 lock the whole /64 and not another /64; 3 failures of a user from two addresses of one /64 lock the user there.
  2. Key both counters on `LimitKeys.of(ip)`.
- **Acceptance criteria:**
  - [x] The new tests fail before the change and pass after it; the existing IPv4 tests stay green.

### [x] T3 — Sign-up limit counts IPv6 by /64 (~5 min)

- **Layer:** adapter.in
- **Files:** `SignUpLimit.java`, `SignUpLimitTests.java`
- **Depends on:** T1
- **What to do:**
  1. Test first: 3 sign-ups from three addresses of one /64 lock the fourth from a fifth address of it, not from another /64; failures from one /64 add up the same way; `release` frees the slot of the /64.
  2. Key every counter on `LimitKeys.of(ip)`.
- **Acceptance criteria:**
  - [x] The new tests fail before the change and pass after it; the existing tests stay green.

### [x] T4 — Docs (~10 min)

- **Layer:** docs
- **Files:** `docs/adr/0017-login-attempt-limit.md`, `docs/adr/0018-sign-up-limit.md`, `docs/ia/pendientes.md`, `docs/ia/decisiones.md`
- **Depends on:** T2, T3
- **What to do:**
  1. Amend ADR 0017 and 0018: the per-IP key is the address for IPv4 and the /64 prefix for IPv6 (#234).
  2. Remove the IPv6 notes of `pendientes.md` (login limit and sign-up limit) and adjust the probing-counter note.
  3. One line in `decisiones.md`.
- **Acceptance criteria:**
  - [x] No document says any more that a /64 can rotate addresses past the limits.

### [x] T5 — Review fixes (~5 min)

- **Layer:** adapter.in
- **Files:** `LimitKeys.java`, `LimitKeysTests.java`, `LoginAttempts.java`, `LoginAttemptsTests.java`
- **Depends on:** T4
- **What to do:** the `revisor-ddd` review found no blocking issue; its improvements:
  1. Tests for `succeeded` and `released` from another address of the same /64 (validated by sabotage: with the raw IP in `undoLast` both go red).
  2. Tests for the /64 border and for an IPv6 with a zone id (`fe80::1%eth0`, left as is); the Javadoc says that the zone, the compatible `::a.b.c.d` form and NAT64 are not folded to IPv4, and that the IP is never `null`.
  3. `LoginAttempts.tryAttempt` computes the key once.
- **Acceptance criteria:**
  - [x] New tests green; the sabotage turned them red.

## Global acceptance criteria

**Specific:**

- [ ] Two addresses of the same /64 share the per-IP and user + IP counters of both limits; IPv4 behaves as before (tests).
- [ ] No DNS lookup is ever made for a limit key.

**Fixed:**

- [ ] All tasks and their criteria are checked.
- [ ] `./mvnw verify` ends in `BUILD SUCCESS` (JUnit + ArchUnit).
- [ ] `./mvnw spring-boot:run` starts and `GET /actuator/health` returns `{"status":"UP"}`.
- [ ] The phase architecture is respected (dependencies point to the hexagon), verified by ArchUnit.
- [ ] The domain only depends on the JDK (rule D1, which also rejects Lombok; ADR 0009 and 0026), verified by ArchUnit: n/a (no domain changes).
- [ ] New tests follow `src/test/CLAUDE.md` (method name in English camelCase + `@DisplayName` in Spanish).
- [ ] No dependencies added beyond the planned ones (or justified in an ADR).
- [ ] If the API changes: n/a (same status codes and bodies).
- [ ] Any new business term is in `docs/dominio/glosario.md`: n/a.
- [ ] Documentation written or changed by this plan is in English.
- [ ] Project status updated: issue status and next step in `docs/ia/estado-del-proyecto.md` (kept short), new decisions in `decisiones.md`, pending items in `pendientes.md` and a row in `historial.md`.

## Risks and open questions

- A /64 shared by several real users (a few mobile carriers hand out one /64 per cell, not per user) would share the quota, like a NAT does for IPv4 today. Accepted: the same trade-off ADR 0017 and 0018 already make for shared IPv4 addresses, and the global sign-up cap keeps working.
