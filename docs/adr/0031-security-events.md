# 0031 · Security events and alerts

- **Status:** accepted · 2026-12-04
- **Issue:** #232 (third of the OWASP security series, A09) · **Amends:** [ADR 0017](0017-login-attempt-limit.md) and [0018](0018-sign-up-limit.md) (lock warnings) · **Related:** [ADR 0024](0024-oauth2-oidc-auth0.md), [0015](0015-jwt-bearer-api.md), [0030](0030-threat-model.md) (W10, P7)

## Context

OWASP A09 (security logging and monitoring failures) asks that attacks leave a trace someone reads. The application had a few loose `log.warn` lines: the start of a login lock, with the user and the IP, and a failed Auth0 return, with the OAuth2 code. It recorded nothing for rejected tokens, denied operations or failed linkings, and nobody was told when an attack was going on. The threat model left W10 and P7 open for this issue.

## Decision

- **One logger, one format.** `SecurityEvents` (input adapters, `adapter.in`) is the only writer of the `security` logger. Each event is one `WARN` line:

  ```
  event=LOGIN_LOCKED origin=3f9a1c07b2de reason=too-many-failures
  ```

- **Eight event types** (`SecurityEvent`):

  | Event | When | Reason |
  | ----- | ---- | ------ |
  | `LOGIN_LOCKED` | A login lock starts (user + IP or IP), once per lock | `too-many-failures` |
  | `SIGN_UP_REJECTED` | A sign-up from an IP over its limit | `limit-reached` |
  | `SIGN_UP_PROBING_LOCKED` | The probing lock of sign-ups starts | `too-many-failures` |
  | `AUTH0_LOGIN_FAILED` | The return from Auth0 fails | The OAuth2 error code |
  | `IDENTITY_LINK_FAILED` | Linking an Auth0 identity fails | `bad-credentials`, `account-unusable`, `already-linked` |
  | `API_TOKEN_REJECTED` | A token that is not valid, or of an unlinked identity | `invalid-token`, `unlinked-identity` |
  | `API_ACCESS_DENIED` | An API operation without the role | The operation's message code |
  | `OPERATION_FORBIDDEN` | A use case rejects a reserved operation (`ForbiddenOperationException`) | Its message code |

  A request without a token (any crawler) and an Auth0 outage (availability, not security) leave no event.

- **No personal data, no secrets.** No user, e-mail, document, IBAN, Auth0 `sub`, IP, URL, token or exception message. The origin is a pseudonym: the first 6 bytes of an HMAC-SHA256 of the IP (its /64 for IPv6, as in the limits), with a random key per start. The same origin repeats within one run, so a burst from one client is visible, but it cannot be turned back into the IP or compared across restarts. The reason is a constant or a code; since an OAuth2 code comes from the request, anything outside `[A-Za-z0-9._-]` becomes `_` and it is cut at 64 characters, so nobody can forge log lines.

- **Alerts.** `SecurityEvents` counts each type in a sliding window. When the window holds the threshold (`app.security.alerts.threshold=10`, `app.security.alerts.window=10m`), it alerts **once** through the output port `SecurityAlerts` (in `application`) and that type stays silent for one window. A failing alert never reaches the caller. Counters are in memory, bounded by the fixed types and the threshold, and lost on restart.

- **Telegram adapter** (`adapter.out.telegram`): `TelegramSecurityAlerts` posts `🚨 Seguridad · <TYPE> se ha repetido <n> veces en <window>` to the Bot API with the JDK `HttpClient`, asynchronously and with a 5-second timeout. It is configured with `APP_ALERTS_TELEGRAM_BOT_TOKEN` and `APP_ALERTS_TELEGRAM_CHAT_ID`; without both it sends nothing (local mode and tests), with only one the application does not start. Failures log only the HTTP status or the exception's class, never the URL, which carries the token.

- **Same bot as CI and Claude Code** (user's decision, 2026-12-04): the variables take the same values as the `TELEGRAM_*` secrets of the repository. The prefix «🚨 Seguridad» tells the messages apart.

## Alternatives

- **A log aggregator with alert rules (Better Stack, Grafana Cloud, Datadog):** the usual setup in production, but another account and a log drain that Render's free plan does not offer.
- **E-mail alerts:** needs an SMTP provider and its secrets; Telegram was already in use for CI.
- **A separate bot for the application:** isolates the token (a leak from Render would not reach CI), but one more bot and secret to look after for a practice project. Discarded by the user's decision; the trade-off is accepted below.
- **Spring Boot Actuator's audit events (`AuditEventRepository`):** they store the principal (personal data) and have no alerting; adapting them costs more than the counter.
- **A security event as a domain event in the outbox:** they are not business facts; the domain and the database would carry infrastructure concerns.
- **Keeping the user in the line:** useful to investigate, but it is personal data in a log kept by a third party (Render). The pseudonym is enough to see a burst.

## Consequences

- W10 and P7 of the threat model are covered: attacks leave a stable, greppable trace and a burst reaches a person within a minute.
- The previous lock warnings (ADR 0017, 0018) and the line `Falló el retorno de Auth0: <code>` are replaced by events. To diagnose a failed Auth0 return, look for `event=AUTH0_LOGIN_FAILED`; its reason is the OAuth2 code.
- **Accepted:** the bot token lives in Render as well as in GitHub: a leak from either means rotating it in both, and in `.claude/settings.local.json`.
- **Accepted:** counters and the pseudonym key are lost on restart; a burst split by a redeploy may not alert.
- **Accepted:** with several instances each one counts on its own (Render's free plan runs one).
- A new event type is a new constant of `SecurityEvent`, a call to `SecurityEvents.record` and a test.
- **A conscious exception in the hexagon:** `SecurityEvents`, in the shared support of `adapter.in`, calls the output port `SecurityAlerts` without going through an application service, like the ownership port (`CustomerOwnershipRepository`). `HexagonalArchitectureTests` allows it only for that support; it is not a new rule for the adapters.
- **"One writer" is about the `security` logger only.** Other warnings that are not security events (for example the 400 of `RestExceptionHandler`) keep their own loggers.
- **The bot is shared since #298:** `TelegramBot` holds the sending, used by `TelegramSecurityAlerts` and by `TelegramDeliveryAlerts`, the alert of the events that could not be delivered ([ADR 0021](0021-domain-event-outbox.md), amendment). Both use the same chat and variables, with a different prefix.
- The threshold is capped at 1000, so the memory of the counters stays bounded whatever the configuration. `TelegramProperties.toString()` hides the token.
