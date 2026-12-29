# 0037 · Per-operation rate limit

- **Status:** accepted · 2026-12-29
- **Issues:** #309 · **Related:** [ADR 0017](0017-login-attempt-limit.md) (client IP and in-memory counters), [ADR 0018](0018-sign-up-limit.md) (sliding windows per IP and a global cap), [ADR 0031](0031-security-events.md) (the rejection is a security event), [ADR 0030](0030-threat-model.md) (threats W13, W20, W21), [ADR 0014](0014-contract-versioning.md) (contract 2.11.0)

## Context

The login attempts (ADR 0017) and the customer sign-ups (ADR 0018) are rate-limited, but the money operations themselves were not. A signed-in user, or anyone behind one IP, could hammer the deposit, withdrawal, transfer, manual-entry and account-opening endpoints: tie up Tomcat workers, grow the in-memory ledger and the database without bound, and amplify a crafted amount (W20, #307). The threat model left this as the accepted residual of W13 and D3. The amount-parse DoS was closed in #307; #309 adds the missing throttle so the residual can move to covered.

## Decision

- **Policy, agreed with the user on 2026-12-29:**
  - At most **20 operations per user** and **40 per client IP** in the last minute.
  - At most **200 operations from everyone together** in the last minute, to bound the memory the counters use, as in ADR 0018.
  - All three windows slide: there is room again when the oldest operation of the minute expires.
  - The limit is checked **before** the operation runs; nothing is recorded when it is rejected, and the longest of the three waits is returned.
- **Scope:** the money operations of both adapters — deposit, foreign-currency deposit (the redemption of a quote, `converted-deposits`), withdrawal, transfer, manual journal entry (admin) and account opening (admin `/accounts/new` and customer `/accounts/another`). The customer sign-up keeps its own limit (ADR 0018) and is not touched. Read queries, the exchange-rate quote (`currency-quotes`: it moves no money, though it does call the provider and store a quote), revaluation and reversal are out of scope.
- **Configurable:** `app.security.operations.max-per-user`, `max-per-ip`, `max-total` and `window` (defaults 20, 40, 200 and 1m); `max-total` cannot be lower than `max-per-ip` or `max-per-user`, and none can be zero or negative.
- **Where:** an input-adapter concern, like the other two limits; the domain and the application layer do not change. `OperationRateLimit` (in memory, with the application's `Clock`) lives in the root of `adapter.in`. `OperationRateLimitCheck` resolves the limit and, on rejection, records the security event and throws `TooManyOperationsException`. An `OperationRateLimitGuard` (a singleton bean that receives a request-scoped `HttpServletRequest` proxy) joins the check, the `ClientIpResolver` and the request so each controller depends on a single collaborator and its PMD coupling grows by one type.
- **Client IP:** the same `ClientIpResolver` and `LimitKeys` as the other limits, so an IPv6 address is counted per /64 prefix (ADR 0017, #234).
- **Security event (ADR 0031):** every rejection is recorded as `OPERATION_RATE_LIMITED` in the `security` logger, without personal data, and a burst alerts once on Telegram like the other events.
- **Answers:**
  - **API:** 429 `ProblemDetail` (`TooManyOperations`, code `error.operation.too-many`) with `Retry-After` in whole seconds, from a dedicated `OperationRateLimitRestExceptionHandler` advice so the already-coupled `RestExceptionHandler` does not grow (the same split as the exchange-rate handler).
  - **Web:** the operation's own form re-renders with a global error with the minutes left, without calling the use case; the `@Valid`/`BindingResult` flow is unchanged.
  - Neither says which limit was reached (contract 2.11.0).

## Alternatives considered

- **Reusing `SignUpLimit` or `LoginAttempts`:** their semantics differ (successful sign-ups, or failures per user and IP cleared on success). A small sibling `OperationRateLimit` is clearer, as in ADR 0018. The shared sliding-window arithmetic was instead extracted to a package-private `SlidingWindowCounter` that both `SignUpLimit` and `OperationRateLimit` use, so the code is not duplicated (it tripped PMD's CPD otherwise).
- **A rate-limiting library (Bucket4j, Resilience4j):** a new dependency for three counters; as in ADR 0017 and 0018, it fits better with shared storage or many limits.
- **Limiting in the application layer:** the limit is about the request origin (user and IP), which the application does not know; keeping it in the input adapter leaves the hexagon untouched.
- **One limit per endpoint:** a single shared per-user/per-IP budget is simpler and bounds the total load, which is what matters for the DoS.

## Consequences

- **The global cap can be used against everyone:** many users or IPs together can fill the 200-per-minute cap and make legitimate operations wait up to a minute. Accepted: it is what bounds the memory, and it is short.
- **Shared IPs:** a family or office behind one IP (NAT), or a /64, shares the per-IP quota of 40.
- **In memory:** the counters reset on restart and are not shared between instances, so on several instances each would allow its own share. Accepted for a single-instance practice deployment, like ADR 0017 and 0018.
- **The full-context and contract tests raise the three limits:** their operations all come from `127.0.0.1` and would otherwise trip the per-IP and global caps.
- **W21 covered, W13/D3 residual closed:** the threat model records the new control and moves the amount-DoS residual of W20 to covered.
