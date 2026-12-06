# 0032 · Exchange-rate provider and quoted foreign-currency deposits

- **Status:** accepted · 2026-12-06
- **Issue:** #257 · **Contract:** `docs/contracts/foreign-currency-deposit.md` · **Related:** [ADR 0007](0007-equipo-back-web-contrato-primero.md), [0019](0019-real-persistence.md), [0029](0029-internationalization.md), [0030](0030-threat-model.md), [0031](0031-security-events.md)

## Context

An account only moves money in its own currency (R4). Customers asked to pay in pounds or dollars, the way a conventional bank does it: the bank **quotes** first (market rate, its margin, an expiry), and if the customer accepts in time the deposit is made in the account's currency at the **locked** rate. This is the first time the application calls an external service for business data (Auth0 and Telegram are about identity and alerts).

## Decision

- **Output port `ExchangeRateProvider`** in `domain.model`: `Optional<ExchangeRate> currentRate(Currency from, Currency to)`. An empty result means "pair not supported" (`UnsupportedCurrencyPairException`, 422). A provider that cannot answer throws `ExchangeRateUnavailableException`, declared in `domain.model` as part of the port's contract because input adapters cannot know `adapter.out`. It is `Translatable` but not a `DomainException` (no business rule is broken): the API answers **503** `error.exchange-rate.unavailable`, without `Retry-After`, and the web shows the message on the form.
- **Two adapters** in `adapter.out.exchangerate`, chosen with `app.exchange-rates.provider`:
  - `fake` (default; tests, Schemathesis, local work): a fixed table, USD/GBP/CHF → EUR.
  - `frankfurter` (`prod`): [Frankfurter](https://frankfurter.dev), the ECB reference rates, free, **no key and no secret**. JDK `HttpClient` and the Jackson Spring Boot already brings: **no new dependency**. Base URL `https://api.frankfurter.dev/v1` (configurable, `app.exchange-rates.base-url`), `GET /latest?base=GBP&symbols=EUR`, a 5-second timeout (`app.exchange-rates.timeout`), redirects not followed. 404 or 422 → empty; timeout, I/O, 5xx or a malformed answer (rate ≤ 0, bad date, broken JSON) → `ExchangeRateUnavailableException`. The response shape was written from the documentation, not checked against the live service from the cloud session: `pendientes.md` keeps the check after the deploy.
- **Rates are daily.** The ECB publishes once a working day; the quote shows the rate date. An intraday provider would be another adapter of the same port (and would need a key: a secret and a new ADR).
- **Bank policy outside the domain.** The margin (`0.005`) and the validity (`30s`) are properties (`QuotePolicyProperties`) that `config` hands to `CurrencyQuoteFactory`; the domain stays without Spring. Applied rate = market rate × (1 − margin), 8 decimals, `HALF_DOWN` (never in the customer's favour by rounding); converted amount = original × applied rate, `HALF_UP` to the account currency's digits (R12).
- **`CurrencyQuote` is its own aggregate**, single use, stored in `currency_quote` (Flyway V4) so it survives a restart. The converted deposit redeems the quote and deposits into the account **in one unit of work** (two aggregates in one transaction, the same trade-off as the transfer). The quote has a `@Version`; the adapter saves it with a flush and turns an optimistic-lock failure into `QuoteAlreadyRedeemedException`, so two simultaneous accepts cannot both deposit (R36). The external call in `quote()` happens **outside** any unit of work, so the global lock is not held during the HTTP call.
- **The transaction keeps the conversion** (R37): nullable `original_amount`, `original_currency` and `exchange_rate` columns on `account_transaction`, all or none (`CHECK`). `MoneyDeposited` keeps its shape (amount in the account's currency).

## Consequences

- One more outbound flow (F10 in the threat model): availability and integrity of the rates depend on a third party. A tampered or broken answer is rejected (rate > 0, valid date), never used.
- With the provider down, quoting fails with a clear 503 or message; everything else, including accepting an already issued quote, keeps working.
- No test calls the real Internet: the Frankfurter adapter is tested against a local `HttpServer`.
- Expired quotes stay in the table; no cleanup job (out of scope).

## Alternatives considered

- **Quotes in memory with a TTL:** simpler, but lost on restart and wrong with several instances.
- **Eventual consistency between the quote and the account:** too much for a practice project.
- **A paid intraday provider:** needs a key (a secret) for no gain in a practice project.
- **Spring's `RestClient`:** equally valid; the JDK `HttpClient` follows the pattern of `adapter.out.telegram`.
