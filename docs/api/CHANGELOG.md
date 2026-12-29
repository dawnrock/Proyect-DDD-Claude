# OpenAPI contract changelog

Changes to `docs/api/openapi.yaml`, newest first. Versioning policy: [ADR 0014](../adr/0014-contract-versioning.md) (major for an incompatible change as `oasdiff breaking` reports it, minor for a compatible addition, patch for documentation only). The CI checks the bump on every pull request.

## 2.11.0 · 2026-12-29 (#309)

Compatible addition.

- **The money operations document the 429** (`TooManyOperations`): opening an account (`POST /api/accounts`), a deposit, a foreign-currency deposit (`POST /api/accounts/{id}/converted-deposits`), a withdrawal, a transfer and a manual journal entry now answer `429 Too Many Requests` with a `Retry-After` header (seconds) and a `ProblemDetail` when the per-operation rate limit is reached, for this user, from this IP or for all of them together in the last minute (ADR 0037). The answer does not say which limit was reached.
- **New error code:** `error.operation.too-many`.

## 2.10.0 · 2026-12-28 (#282)

Compatible addition.

- **Every operation documents the 500** (`InternalServerError`): an unexpected failure answers a `ProblemDetail` in the language of `Accept-Language`, also when it happens before the operation starts (for example, while the token is checked). Until now it was the framework's own JSON (`timestamp`, `status`, `error`, `path`), which the contract did not mention. The answer never says what failed.
- **New error code:** `server.unexpected`.
- **A malformed address, parameter or header under `/api/`** that Spring rejects before an operation now answers the 400 `ProblemDetail` the contract already promised, with `request.malformed`; it was the framework's JSON too. What the server itself (Tomcat) cannot read, such as control characters in a header, still gets its own 400.
- **`POST /api/auth/token`** answers that 500, not a 401 `auth.bad-credentials`, when the user cannot be looked up.

## 2.9.0 · 2026-12-07 (#261)

Compatible addition.

- **New `POST /api/bank/general-ledger/revaluations`** (`revalueForeignCurrencyPosition`, tag `bank`): revalues the bank's foreign-currency position at the day's rate. It asks the exchange-rate provider for every currency held and books, per currency, the difference between its foreign balance at that rate (rounded to cents) and its booked value as an unrealized FX gain or loss (R45); a currency is revalued at most once per rate date, so a second call with the same rate books nothing (R46). No request body. The 200 carries a `RevaluationResult` (not 201: a pass may book nothing): one `CurrencyRevaluation` per currency with `currency`, `rate` and `rateDate` (omitted with `NO_RATE`), `difference` (signed, zero unless `BOOKED`) and `status` (`BOOKED`, `UNCHANGED`, `ALREADY_REVALUED`, `NO_RATE`). Administrator only (R41): errors 401 and 403 (`error.forbidden.revaluation`); **503** when the provider cannot give every rate (nothing is booked). The same pass runs every day at 17:00 Madrid time.
- **`CurrencyLedgerTotals` gains `revaluation`** (required: the accumulated difference of the currency's revaluations, already inside `ledgerValue`, zero for the ledger currency and a currency never revalued) **and the optional `lastRevaluationRate` and `lastRevaluationDate`**, omitted until the currency is revalued. A revaluation counts in the `operations` of its currency's row.
- **`LedgerTotals` gains `unrealizedFxGains` and `unrealizedFxLosses`** (required), the balances of the two new ledger accounts that only revaluations move. `reconciled` is unchanged: a revaluation never touches customer deposits (R42).
- **New schemas** `RevaluationResult` and `CurrencyRevaluation`.
- **New error code:** `error.forbidden.revaluation`.

## 2.8.0 · 2026-12-07 (#260)

Compatible addition.

- **New `GET /api/bank/general-ledger/entries`** (`listManualJournalEntries`): the manual journal entries and the entries that reverse them, newest first; automatic entries are not listed. 200 with a `ManualJournalEntry[]`; errors 401 and 403.
- **New `POST /api/bank/general-ledger/entries`** (`postManualJournalEntry`): posts an adjustment of the bank's books with a reason (R43): at least two lines whose debits equal credits, never on customer deposits, and a foreign amount only (and always) on the foreign-currency position. The 201 carries a `ManualJournalEntry` and has no `Location` header (there is no operation to read a single entry). Errors: 400, 401, 403, 415 and 422.
- **New `POST /api/bank/general-ledger/entries/{entryId}/reversal`** (`reverseManualJournalEntry`): reverses a manual entry once, with a new entry with the same lines on the opposite sides and a reason (R44); the original is never changed. The 201 carries the `ManualJournalEntry` of the reversal (`kind` `REVERSAL`, `reverses`); the reversed entry then shows `reversedBy` in the list. Errors: 400, 401, 403, 404, 415 and 422 (not manual, or already reversed, also when two requests arrive at once).
- **`LedgerTotals` gains `operatingExpenses` and `bankEquity`** (required), the balances of the two new ledger accounts that only manual entries move. `reconciled` is unchanged: a manual entry never touches customer deposits (R42). A manual line on the foreign-currency position counts in its currency's row of `currencies`.
- **New schemas** `ManualJournalEntryRequest`, `ManualJournalLineRequest`, `ReversalRequest`, `ManualJournalEntry` and `ManualJournalLine`; new examples in the responses `Forbidden`, `BadRequest`, `NotFound` and `UnprocessableContent`.
- **New error codes:** `error.forbidden.journal-entries`, `error.journal-entry.unbalanced`, `error.journal-entry.lines`, `error.journal-entry.customer-deposits`, `error.journal-entry.reason`, `error.journal-entry.foreign-amount`, `error.journal-entry.not-manual`, `error.journal-entry.already-reversed`, `error.journal-entry.not-found` and `validation.journal-entry.*` (`account`, `side`, `reason`, `lines-max`, `foreign-amount`).

## 2.7.0 · 2026-12-07 (#259)

Compatible addition.

- **New `GET /api/bank/general-ledger`** (`getGeneralLedger`, tag `bank`): the double-entry general ledger kept in EUR, in which every approved deposit and withdrawal and every currency exchange is booked (R38, R39, R42). The 200 carries a `GeneralLedger`: one row per currency (the ledger currency first, then the others by code) and the ledger total, where debits equal credits and customer deposits come next to the sum of the accounts' balances (`reconciled`). Administrator only (R41): errors 401 and **403** (`error.forbidden.general-ledger`).
- **New schemas** `GeneralLedger`, `CurrencyLedgerTotals` and `LedgerTotals`, and the tag `bank`.
- **New error code:** `error.forbidden.general-ledger`.

## 2.6.0 · 2026-12-06 (#257)

Compatible addition.

- **New `POST /api/accounts/{id}/currency-quotes`** (`quoteForeignCurrencyDeposit`): quotes the deposit of an amount in another currency. It reads the market rate of the provider, applies the bank's margin and fixes an expiry; the 201 carries a `CurrencyQuote` and has no `Location`. Errors: 400, 401, 404, 415, 422 (the account's own currency, a pair the provider does not publish, or an amount that converts to zero) and **503** (provider down, no `Retry-After`).
- **New `POST /api/accounts/{id}/converted-deposits`** (`depositConvertedAmount`): accepts a quote and deposits its converted amount at the quoted rate; the 201 is a `Transaction` with `conversion`. Errors: 400, 401, 404 (unknown quote, or another account's), 415, 422 (expired or already used).
- **`Transaction` gains the optional property `conversion`** (`originalAmount`, `originalCurrency`, `appliedRate`), present only on a converted deposit and omitted otherwise.
- **New schemas** `QuoteRequest`, `CurrencyQuote`, `ConvertedDepositRequest` and `Conversion`, and the response `ServiceUnavailable`; new examples in `NotFound` and `UnprocessableContent`.
- **New row 503 in the status table** of `info.description`.
- **New error codes:** `error.currency-quote.not-found`, `error.currency-quote.expired`, `error.currency-quote.redeemed`, `error.currency-quote.too-small`, `error.currency-pair.unsupported` and `error.exchange-rate.unavailable`.

## 2.5.1 · 2026-12-02 (#226)

Documentation only ([ADR 0029](../adr/0029-internationalization.md)).

- **`Accept-Language` supports Catalan (`ca`) and Basque (`eu`)**, besides `es` (default) and `en`, with examples for both. The error texts (`ProblemDetail`) follow them; `code`, status codes and payloads do not change.

## 2.5.0 · 2026-12-01 (#224)

Compatible addition ([ADR 0029](../adr/0029-internationalization.md)).

- **New optional property `code` in every error (`ProblemDetail`)**, stable and meant for clients.
  - Business and value errors carry the exception's code, for example `error.initial-deposit.insufficient` or `validation.tax-id.format`.
  - The API's own errors carry fixed codes: `request.*`, `media-type.unsupported` and `auth.*`.
- **`title`, `detail` and the per-field `errors` follow `Accept-Language`.** Spanish is the default, and English is supported. Without the header, the texts are the same as before.
- **No status code changes.**

## 2.4.0 · 2026-12-01 (#223)

Compatible addition ([ADR 0029](../adr/0029-internationalization.md)).

- **New optional header `Accept-Language`** (`components.parameters.AcceptLanguage`) on every operation: the preferred language of the response texts.
  - Supported languages: `es`, the default, and `en`.
  - The best supported match wins. An unsupported or malformed value falls back to `es` and never fails the request.
  - The web's `lang` cookie, when present, takes precedence.
- **No response changes yet.** From #224, the error texts (`ProblemDetail`) follow this header.

## 2.3.1 · 2026-11-27 (#199)

Documentation only ([ADR 0024](../adr/0024-oauth2-oidc-auth0.md)).

- **Two modes:** with local authentication (development, tests, the demo) nothing changes. In the realistic mode (production) only Auth0 access tokens are accepted, and `POST /api/auth/token` and `POST /api/customers` do not exist (404): customers sign up on the web through Auth0 (#198).
- **`signUp` and `bearerAuth`:** documented as available only with local authentication.
- **401:** new example `missingTokenRealisticMode`; without a token, the realistic mode's `detail` asks for an Auth0 access token instead of `POST /api/auth/token`. Same status, title and headers.

## 2.3.0 · 2026-11-26 (#197)

Compatible addition ([ADR 0024](../adr/0024-oauth2-oidc-auth0.md)).

- **New security scheme `auth0`** (`openIdConnect`, discovery at `/api-docs/openid-configuration`): every protected operation accepts either the API's own token (`bearerAuth`, unchanged) or an Auth0 access token for the API's audience. The token's `sub` must be linked to a monA Bank user on the web; roles come from monA Bank.
- **401:** also for an Auth0 token for another audience or from another issuer, and for an Auth0 identity that is not linked (new example `unlinkedAuth0Identity`, with its own `detail`).
- **`POST /api/auth/token`:** documented as available only while local authentication is on. No change in the default configuration.
- **503:** an Auth0 token while Auth0's public keys cannot be read (documented in the status table; it only happens with Auth0 configured).

## 2.2.4 · 2026-11-25 (#178)

Documentation only.

- **Bank name:** descriptions, summaries and the `DuplicateCustomer` example write the bank's name as «monA Bank» instead of «Mon-A Bank», like the web and the error messages ([ADR 0022](../adr/0022-brand-identity.md)). No field, value format or status changes.

## 2.2.3 · 2026-11-24 (#157)

Documentation only.

- **`TokenRequest.username`:** case-insensitive, and surrounding spaces are ignored: `" ADA "` gets a token for `ada`. Since #150 the users are in PostgreSQL, which compares the username case-sensitively, so `Ada` was answered with 401; now the login normalises it first (#157).

## 2.2.2 · 2026-11-23 (#139)

Documentation only ([ADR 0018](../adr/0018-sign-up-limit.md)).

- **`signUp` and `TooManySignUps`:** the 429 also comes after 10 failed sign-ups in the last hour from one IP because the username was taken or the document already belongs to a customer. Same response, status and headers.

## 2.2.1 · 2026-11-23

Documentation only.

- **Error table:** the summary of status codes in `info.description` gets the 429 row (`Demasiados intentos` when asking for a token, ADR 0017; `Demasiadas altas` when signing up, ADR 0018). The operations already declared it since 2.1.0 and 2.2.0.

## 2.2.0 · 2026-11-23 (#131)

Limit on customer sign-ups ([ADR 0018](../adr/0018-sign-up-limit.md)).

- **New response:** `signUp` answers 429 (`TooManySignUps`, `ProblemDetail` with a `Retry-After` header in seconds) after 3 successful sign-ups from one IP, or 50 from all IPs together, within the last hour. Failed sign-ups do not count. A compatible addition: no request or existing response changes.

## 2.1.0 · 2026-11-20 (#130)

Limit on login attempts ([ADR 0017](../adr/0017-login-attempt-limit.md)).

- **New response:** `issueToken` answers 429 (`TooManyRequests`, `ProblemDetail` with a `Retry-After` header in seconds) after 3 failures for a user from one IP, or 10 from one IP with any user, for 30 minutes and even with the right password. A compatible addition: no request or existing response changes.

## 2.0.0 · 2026-11-18 (#122)

Authentication with JWT Bearer tokens ([ADR 0015](../adr/0015-jwt-bearer-api.md)).

- **Incompatible:** HTTP Basic is no longer accepted. The global security scheme is now `bearerAuth` (`http`, `bearer`, JWT) instead of `basicAuth`. `oasdiff breaking` reports it on the seven protected operations (`api-security-removed`).
- **New operation:** `issueToken` (`POST /api/auth/token`, tag `auth`, public): credentials in a JSON body (`TokenRequest`) in exchange for an `AccessToken` (`accessToken`, `tokenType: Bearer`, `expiresIn` in seconds, 900 by default). Wrong credentials give 401.
- **401 responses:** they now carry `WWW-Authenticate: Bearer` and two examples (no token; invalid or expired token). The 401 of `signUp` only happens with an invalid Bearer token.

## 1.0.0 · 2026-11-17 (#112)

First stable version, after the OpenAPI course review. No change to the API itself; the contract reached this state through the earlier `0.x` versions, all published as `0.1.0`:

- **Operations:** list, open and look up checking accounts; replace an IBAN with a generated one (admin); deposits, withdrawals and transfers; public customer sign-up (`POST /api/customers`).
- **Errors:** `ProblemDetail` (RFC 9457) in Spanish for 400, 401, 403, 404, 415 and 422 (#108, #110).
- **Documentation:** named examples on every success response and on the shared 422, `info.contact`, the Render server and a relative server for Swagger UI (#109, #110, #111).

Incompatible changes made under `0.1.0`, recorded here instead of in the operations' descriptions:

- **#18:** the body of `POST /api/accounts` no longer carries `accountNumber` or `segment` (the bank assigns the IBAN and the segment is computed); it carries `holderTaxId`.
- **#103:** `holderTaxId` accepts a DNI or a NIE and its control letter is checked; `holderName` and `ownerUsername` are only required for a new customer, together with the new `holderEmail`; for an existing customer (same document) they are absent, blank or equal to theirs, and different data fail with 400.
- **#108:** amounts go from 0.005 to 999,999,999.99; `currency` is `EUR` (or `null`); optional strings accept `null`; the public sign-up documents its 401.
