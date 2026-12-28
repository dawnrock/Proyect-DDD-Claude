# 0018 · Limit on customer sign-ups

- **Status:** accepted · 2026-11-23
- **Issues:** #131, #139 (probing limit) · **Amends:** [ADR 0012](0012-customer-self-sign-up.md) (accepted risk "no rate limit") · **Related:** [ADR 0017](0017-login-attempt-limit.md) (client IP and in-memory counters), [ADR 0014](0014-contract-versioning.md) (contract 2.2.0) · **Amended by:** [ADR 0031](0031-security-events.md) (#232: a rejected sign-up and the start of the probing lock are security events)

## Context

The public customer sign-up (`/signup` on the web, `POST /api/customers` on the API, #103) had no limit, a risk accepted in ADR 0012. With the application public on Render, anyone could create customers, accounts and users without end, and since everything lives in memory that could also exhaust the 512 MB instance. The issue was split from #130 by the user on 2026-11-20: a sign-up does not guess passwords, so it needs its own mechanism.

## Decision

- **Policy, agreed with the user on 2026-11-23:**
  - At most **3 successful sign-ups per client IP** in the last hour.
  - At most **50 successful sign-ups from all IPs together** in the last hour, so that someone with many IPs cannot keep filling the memory.
  - Both windows slide: there is room again when the oldest sign-up of the hour expires.
  - **Failed sign-ups do not count** towards those two limits (duplicate document, username taken, short password, business rule): they use no memory, and a user fixing a typo is not punished.
- **Probing limit (#139, agreed with the user on 2026-11-23):** a failed sign-up that reveals that a **username is taken** or that a **document already belongs to a customer** counts for a third per-IP window. After **10 of them in the last hour**, the IP cannot try more sign-ups, even with valid data, until the oldest expires. Other failures (short password, minimum deposit, wrong DNI letter, validation) reveal nothing and do not count. A username found taken only when creating the user counts too since #285: the whole sign-up is undone, so it is a failure like the others.
- **Configurable:** `app.security.sign-ups.max-per-ip`, `max-total`, `max-failures-per-ip` and `window` (defaults 3, 50, 10 and 1h); `max-total` cannot be lower than `max-per-ip`.
- **Where:** an input-adapter concern, like the login limit; the domain and the application layer do not change. `SignUpLimit` (in memory, with the application's `Clock`) lives in the root of `adapter.in`. `CustomerRegistration`, shared by the web and REST adapters and already `synchronized`, reserves a slot before calling the use case and releases it if the sign-up fails, so a burst of simultaneous requests cannot exceed either limit.
- **Client IP:** the same `ClientIpResolver` as the login limit (#133), now a bean with `resolve(HttpServletRequest)`.
- **Answers:**
  - **API:** 429 `ProblemDetail` (`TooManySignUps`) with `Retry-After` in seconds.
  - **Web:** a message in the form with the minutes left. The web checks the limit, without reserving, already at step 1, so nobody fills in the three steps for nothing; the last step reserves the slot, since the limit may fill up meanwhile.
  - Neither says which limit was reached.

## Alternatives considered

- **Reusing `LoginAttempts`:** its semantics differ (failures per user and IP, cleared on success, lock counted from the last failure). A small sibling class is clearer than parameterising it.
- **A rate-limiting library (Bucket4j, Resilience4j):** a new dependency for two counters; as in ADR 0017, it fits better with several limits or shared storage.
- **CAPTCHA or e-mail verification:** an external service and more friction for a practice project.
- **A cap measured in memory (bytes):** hard to measure reliably in the JVM; the number of sign-ups is a good enough proxy.

## Consequences

- **The global cap can be used against everyone:** someone with many IPs can fill it and stop legitimate sign-ups for up to an hour. Accepted: it is what keeps the memory bounded, and login and operations keep working.
- **Shared IPs:** a family or office behind one IP (NAT) shares the quota of 3 sign-ups and of 10 revealing failures.
- **In memory:** the counters reset on restart and are not shared between instances.
- **IPv6 (#234):** the per-IP counters (sign-ups and revealing failures) key on the /64 prefix of an IPv6 address (`LimitKeys`, ADR 0017), so rotating addresses inside a /64 no longer gets past them. A /64 shared by several people shares the quota, like a NAT.
- The full-context test and the contract tests raise the three limits: all their sign-ups come from `127.0.0.1`.
