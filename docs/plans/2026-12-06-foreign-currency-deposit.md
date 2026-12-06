# Plan: Foreign-currency deposit with an exchange-rate quote

- **Issue:** [#257](https://github.com/dawnrock/Proyect-DDD-Claude/issues/257)
- **Type:** feature
- **Phase:** 2 · Hexagonal architecture
- **Base branch:** `Hexagonal`
- **Date:** 2026-12-06
- **Status:** done (approved 2026-12-06, with the proposed answers to the open questions)
- **Total estimate:** ~150 min (19 tasks: T0 + 12 back + 4 web + 2 both)

## Goal

Today an account only accepts movements in its own currency (R4): a customer cannot pay pounds or dollars into a euro account. We add a **foreign-currency deposit** that works like a conventional bank. First the bank **quotes**: it reads the market rate from an external provider, applies its **margin** and fixes an **expiry**. The customer sees the quote, and if they accept before it expires the deposit is made in the account's currency at the **locked** rate. The transaction keeps the original amount and the applied rate. R4 is unchanged: the account still only operates in its currency; the conversion happens before the deposit.

### Out of scope

- Withdrawals and transfers in a foreign currency (they would reuse the quote later).
- Accounts opened in a currency other than EUR.
- Intraday rates and a paid FX provider: the ECB reference rates (daily) through Frankfurter are enough for this practice project; another provider would be another adapter of the same port.
- Changing `Monolithic` (frozen).
- The `MoneyDeposited` event keeps its shape (amount in the account's currency).

## Context

Note: the issue body was written before #219; commands and views are `record`s (ADR 0028), not Immutables.

| Layer / package | File | Change |
| --------------- | ---- | ------ |
| `domain.model` | `ExchangeRate.java` (new) | VO: currency pair, rate (> 0), date of the rate; `convert(MonetaryAmount)` |
| `domain.model` | `CurrencyConversion.java` (new) | VO: original amount, applied rate, converted amount |
| `domain.model` | `CurrencyQuote.java` (new) | Entity (own aggregate, single use): account, original amount, market rate, margin, applied rate, converted amount, quoted at, expires at, redeemed |
| `domain.model` | `CurrencyQuoteFactory.java` (new) | Factory with the `ExchangeRateProvider` port, the margin and the validity |
| `domain.model` | `ExchangeRateProvider.java`, `CurrencyQuoteRepository.java` (new) | Output ports |
| `domain.model` | `QuoteExpiredException`, `QuoteAlreadyRedeemedException`, `UnsupportedCurrencyPairException`, `ExchangeRateUnavailableException` (new) | Domain exceptions with `Translatable` codes (ADR 0029) |
| `domain.model` | `Transaction.java`, `CheckingAccount.java` | Optional `CurrencyConversion` on a deposit; `CheckingAccount.deposit(CurrencyConversion)` |
| `application` | `ForeignCurrencyDepositCommands.java` (input port), `ForeignCurrencyDepositService.java`, `QuoteDepositCommand`, `ConvertedDepositCommand`, `CurrencyQuoteSummary`, `ConversionSummary` (new); `TransactionSummary`, `AccountViews` | Quote and deposit use cases; the conversion in the transaction view |
| `adapter.out.exchangerate` (new) | `FakeExchangeRateProvider`, `FrankfurterExchangeRateProvider`, `ExchangeRateProperties` | Fixed table (default, tests) and the real one with the JDK `HttpClient` (same pattern as `adapter.out.telegram`, no new dependency) |
| `adapter.out.persistence` | `V4__currency_conversion.sql`, `CurrencyQuoteEntity`, `JpaCurrencyQuoteRepository`, `TransactionEntity`, `CheckingAccountMapper` | Quote table; conversion columns on `account_transaction` |
| `config` | `DomainConfiguration.java`, `application.properties` | Wiring; `app.exchange-rates.*` (provider, margin, validity, base URL, timeout) |
| `adapter.in.rest` | `AccountController` or new `CurrencyQuoteController`, `RestExceptionHandler`, requests/responses | `POST /api/accounts/{id}/currency-quotes`, `POST /api/accounts/{id}/converted-deposits` |
| `adapter.in.web` | `DepositWebController`, new `CurrencyQuoteWebController`, account detail template, `static/js` | Currency selector, quote panel with countdown, accept |
| `i18n` | `messages*.properties` (es, en, ca, eu) | Error codes and web texts |
| tests | `HexagonalArchitectureTests` | Register the `exchangerate` adapter |
| docs | ADR 0032, `threat-model.md`, `glosario.md`, `openapi.yaml` + `CHANGELOG.md`, `fase-2-hexagonal.md`, contract | — |

**DDD decisions**

- `CurrencyQuote` is its **own aggregate** (it lives before the deposit and can expire unused). The converted deposit changes two aggregates in one unit of work (quote redeemed + account), the same trade-off as the transfer; the alternative (eventual consistency) is too much for a practice project.
- The **margin** and the **validity** are bank policy: `config` reads them from properties and passes them to `CurrencyQuoteFactory` (the domain stays without Spring). Defaults: margin 0.5 %, validity 30 s.
- **Applied rate** = market rate × (1 − margin), with 8 decimals (`HALF_DOWN`, never in the customer's favour by rounding); the **converted amount** is rounded to the account currency's digits with `HALF_UP` (R12).
- **Time** comes from the existing `Clock` bean, so tests can advance it to make a quote expire.
- A provider that cannot answer (timeout, 5xx) throws `ExchangeRateUnavailableException`, declared in `domain.model` as part of the port's contract (input adapters cannot know `adapter.out`): REST 503. An unknown pair: `Optional.empty()` → `UnsupportedCurrencyPairException`, 422.
- The default provider is the **fake** one (deterministic for tests, Schemathesis and local work); `prod` uses Frankfurter (`app.exchange-rates.provider=frankfurter`).

**New business rules (glossary)**

| Rule | Text |
| ---- | ---- |
| R33 | An exchange rate is positive and converts only amounts in its source currency |
| R34 | A quote applies the bank's margin to the market rate and is only issued for a currency other than the account's that the provider supports |
| R35 | An expired quote cannot be redeemed |
| R36 | A quote is redeemed at most once, and only on the account it was issued for |
| R37 | A converted deposit is made in the account's currency at the quoted rate and keeps the original amount and the applied rate |

## Tasks

### [x] T0 — Contract (~10 min)

- **Side:** both
- **Layer:** application · docs
- **Files:** `docs/contracts/foreign-currency-deposit.md`, `ForeignCurrencyDepositCommands`, `QuoteDepositCommand`, `ConvertedDepositCommand`, `CurrencyQuoteSummary`, `ConversionSummary` (records without logic), optional `conversion` in `TransactionSummary`, fragment of `docs/api/openapi.yaml`
- **Depends on:** —
- **What to do:**
  1. Write the contract from `implement-plan-team/assets/contract-template.md`:
     - `quote(Caller, QuoteDepositCommand(accountId, amount, currency))` → `CurrencyQuoteSummary(id, accountId, originalAmount, originalCurrency, convertedAmount, accountCurrency, marketRate, margin, appliedRate, rateDate, quotedAt, expiresAt)`.
     - `deposit(Caller, ConvertedDepositCommand(accountId, quoteId))` → `TransactionSummary` with `Optional<ConversionSummary> conversion` (original amount, original currency, applied rate).
  2. Errors:

     | Error | HTTP status |
     | ----- | ----------- |
     | unknown account / not the caller's | 404 |
     | unknown quote, or one from another account | 404 |
     | quote expired / already redeemed | 422 |
     | same currency as the account / unsupported pair | 422 |
     | provider unavailable | 503 |
     | invalid amount or currency | 400 |

  3. REST:
     - `POST /api/accounts/{id}/currency-quotes` → 201 + `Location` + `CurrencyQuoteResponse`.
     - `POST /api/accounts/{id}/converted-deposits` with `{quoteId}` → 201 + `TransactionResponse` with an optional `conversion`.
  4. Screens: deposit form with a currency selector; the quote panel (htmx) with the amounts, rate, margin, countdown and «Aceptar»/«Cancelar».
  5. backend-dev and web-dev review and agree on the contract.
- **Acceptance criteria:**
  - [x] Contract agreed and frozen in a commit; `./mvnw verify` compiles against the new types.

### [x] T1 — `ExchangeRate` value object (~5 min)

- **Side:** back
- **Layer:** domain
- **Files:** `domain/model/ExchangeRate.java`, `ExchangeRateTests.java`
- **Depends on:** T0
- **What to do:**
  1. `record ExchangeRate(Currency from, Currency to, BigDecimal rate, LocalDate date)` with validation (R33: rate > 0, different currencies).
  2. `convert(MonetaryAmount)`: requires `from` (`CurrencyMismatchException` otherwise) and rounds to `to`'s digits.
- **Acceptance criteria:**
  - [x] Tests for a non-positive rate, equal currencies, conversion with rounding (GBP → EUR, USD → EUR) and conversion of an amount in another currency.

### [x] T2 — `CurrencyQuote` and its errors (~10 min)

- **Side:** back
- **Layer:** domain
- **Files:** `domain/model/CurrencyQuote.java`, `CurrencyConversion.java`, `QuoteExpiredException.java`, `QuoteAlreadyRedeemedException.java`, `CurrencyQuoteTests.java`
- **Depends on:** T1
- **What to do:**
  1. `CurrencyQuote.issue(accountId, originalAmount, marketRate, margin, now, validity)`, plus `reconstitute(...)` for persistence; private constructor; accessors in record style.
  2. `redeem(UUID accountId, Instant now)` → `CurrencyConversion`.
     - Another account → `IllegalArgumentException` (the application turns it into a 404).
     - Expired → `QuoteExpiredException` (R35).
     - Already redeemed → `QuoteAlreadyRedeemedException` (R36).
  3. Exceptions with `error.*` codes.
- **Acceptance criteria:**
  - [x] Tests: applied rate with the margin (R34), converted amount, expiry exactly at `expiresAt`, double redemption, and another account.

### [x] T3 — Converted deposit in the account (~10 min)

- **Side:** back
- **Layer:** domain
- **Files:** `Transaction.java`, `CheckingAccount.java`, `CheckingAccountTests.java`, `TransactionTests.java`
- **Depends on:** T2
- **What to do:**
  1. `Transaction` gains an optional `CurrencyConversion` (factory `convertedDeposit`, `reconstitute` overload, `conversion()` → `Optional`).
  2. `CheckingAccount.deposit(CurrencyConversion)`:
     - Same rules as `deposit` (R4 on the converted amount).
     - Records `MoneyDeposited` and reviews the segment as usual.
- **Acceptance criteria:**
  - [x] Tests: the balance grows by the converted amount, the transaction keeps the original amount and rate (R37), and a conversion into another currency is rejected (R4).
  - [x] `DomainIsolationTests` stays green.

### [x] T4 — Ports and `CurrencyQuoteFactory` (~10 min)

- **Side:** back
- **Layer:** domain
- **Files:** `ExchangeRateProvider.java`, `CurrencyQuoteRepository.java`, `UnsupportedCurrencyPairException.java`, `ExchangeRateUnavailableException.java`, `CurrencyQuoteFactory.java`, `CurrencyQuoteFactoryTests.java`
- **Depends on:** T2
- **What to do:**
  1. Port `Optional<ExchangeRate> currentRate(Currency from, Currency to)`; `ExchangeRateUnavailableException` documented as part of its contract.
  2. Repository port: `save`, `findById`.
  3. Factory: `quote(CheckingAccount account, MonetaryAmount original, Instant now)`.
     - Same currency as the account → `UnsupportedCurrencyPairException` (R34).
     - An unknown pair → the same exception.
     - Uses the margin and validity received in its constructor.
- **Acceptance criteria:**
  - [x] Tests with a stub of the port: quote issued, same currency, unknown pair, provider unavailable propagated.

### [x] T5 — Use case: quote (~10 min)

- **Side:** back
- **Layer:** application
- **Files:** `ForeignCurrencyDepositService.java`, `ForeignCurrencyDepositServiceTests.java`
- **Depends on:** T0, T4
- **What to do:**
  1. `quote(...)` loads the account with `AccountAccess` (ownership, ADR 0008), asks the factory and saves the quote in a unit of work.
  2. Maps it to `CurrencyQuoteSummary`.
- **Acceptance criteria:**
  - [x] Tests: the owner gets a quote, someone else's account → `AccountNotFoundException`, the quote is saved.

### [x] T6 — Use case: converted deposit (~10 min)

- **Side:** back
- **Layer:** application
- **Files:** `ForeignCurrencyDepositService.java`, `AccountViews.java`, `ForeignCurrencyDepositServiceTests.java`
- **Depends on:** T3, T5
- **What to do:**
  1. `deposit(...)`, in one unit of work:
     - Load the account (ownership) and the quote.
     - Unknown quote or another account → `CurrencyQuoteNotFoundException` (`NotFoundException`, 404).
     - `redeem` with the `Clock`, `account.deposit(conversion)`, save both.
  2. `AccountViews.toTransaction` fills `conversion`.
- **Acceptance criteria:**
  - [x] Tests:
    - Deposit within the validity.
    - Expired after advancing the clock.
    - Double redemption.
    - Another account's quote.
    - Nothing is saved when it fails.

### [x] T7 — Fake provider (~5 min)

- **Side:** back
- **Layer:** adapter.out
- **Files:** `adapter/out/exchangerate/FakeExchangeRateProvider.java`, its test, `HexagonalArchitectureTests.java`
- **Depends on:** T4
- **What to do:**
  1. Fixed table (USD, GBP, CHF → EUR, with the date of the table), `@ConditionalOnProperty(app.exchange-rates.provider=fake, matchIfMissing = true)`.
  2. Register `.adapter("exchangerate", "..adapter.out.exchangerate..")` in ArchUnit.
- **Acceptance criteria:**
  - [x] Test of the table and of an unknown pair (empty).
  - [x] ArchUnit is green, and it goes red if the adapter imports `adapter.in` (check by breaking it).

### [x] T8 — Frankfurter provider (~10 min)

- **Side:** back
- **Layer:** adapter.out
- **Files:** `FrankfurterExchangeRateProvider.java`, `ExchangeRateProperties.java`, `FrankfurterExchangeRateProviderTests.java`
- **Depends on:** T7
- **What to do:**
  1. JDK `HttpClient` with a timeout (as `TelegramSecurityAlerts`) and the base URL from properties.
  2. Call `GET {base}/latest?from=GBP&to=EUR` and parse with the Jackson that Spring Boot already brings (`rates`, `date`).
  3. Map the outcomes:
     - 404/422 or a missing currency → empty.
     - Timeout, I/O or 5xx → `ExchangeRateUnavailableException`.
  4. Check the current base URL and response shape in the Frankfurter docs when implementing (the ADR records it).
- **Acceptance criteria:**
  - [x] Tests against a local `com.sun.net.httpserver.HttpServer`: rate read, pair unknown, 500 and timeout. No test calls the real Internet.

### [x] T9 — Quote persistence (~10 min)

- **Side:** back
- **Layer:** adapter.out
- **Files:** `db/migration/V4__currency_conversion.sql`, `CurrencyQuoteEntity.java`, `CurrencyQuoteJpaRepository.java`, `JpaCurrencyQuoteRepository.java`, `CurrencyQuoteRepositoryContract` + its JPA test
- **Depends on:** T4
- **What to do:**
  1. Table `currency_quote`:
     - Account, original amount and currency.
     - Market rate (`numeric(19, 8)`), margin, applied rate, rate date.
     - Converted amount and currency.
     - `quoted_at`, `expires_at`, `redeemed`.
  2. Adapter with `reconstitute`.
- **Acceptance criteria:**
  - [x] The repository contract passes on H2; Flyway migrates from V3 without errors.

### [x] T10 — Conversion in the stored transaction (~5 min)

- **Side:** back
- **Layer:** adapter.out
- **Files:** `V4__currency_conversion.sql` (same migration), `TransactionEntity.java`, `CheckingAccountMapper.java`, their test
- **Depends on:** T3, T9
- **What to do:**
  1. Nullable columns `original_amount`, `original_currency`, `exchange_rate` on `account_transaction`.
  2. Map the conversion both ways.
- **Acceptance criteria:**
  - [x] Round-trip test of an account with a converted deposit; old transactions without conversion still load.

### [x] T11 — Wiring and properties (~5 min)

- **Side:** back
- **Layer:** config
- **Files:** `DomainConfiguration.java`, `application.properties`, `application-prod.properties`
- **Depends on:** T6, T8, T10
- **What to do:**
  1. Beans for `CurrencyQuoteFactory` (margin, validity) and `ForeignCurrencyDepositService`.
  2. Properties:
     - `app.exchange-rates.provider=fake` (`frankfurter` in `prod`).
     - `margin=0.005`, `quote-validity=30s`, `base-url`, `timeout=5s`.
- **Acceptance criteria:**
  - [x] The context starts with each provider (`@SpringBootTest` with the property); `GET /actuator/health` is `UP`.

### [x] T12 — REST: quotes (~10 min)

- **Side:** back
- **Layer:** adapter.in
- **Files:** `CurrencyQuoteController.java`, `QuoteRequest.java`, `CurrencyQuoteResponse.java` (`@JsonPropertyOrder`), `RestExceptionHandler.java`, `messages*.properties`, WebMvc test
- **Depends on:** T0, T11
- **What to do:**
  1. `POST /api/accounts/{id}/currency-quotes` → 201 + `Location`.
  2. Errors:
     - `QuoteExpired`, `QuoteAlreadyRedeemed` and `UnsupportedCurrencyPair` → 422.
     - `ExchangeRateUnavailable` → 503.
  3. Error codes in the four languages.
- **Acceptance criteria:**
  - [x] WebMvc tests for the 201, 400, 404, 422 and 503 responses with a stub of the input port (no full context, `AdapterTestIsolationTests`).

### [x] T13 — REST: converted deposit (~5 min)

- **Side:** back
- **Layer:** adapter.in
- **Files:** `CurrencyQuoteController.java` (or `AccountController`), `ConvertedDepositRequest.java`, `TransactionResponse.java`, WebMvc test
- **Depends on:** T12
- **What to do:**
  1. `POST /api/accounts/{id}/converted-deposits` → 201 with `conversion`.
  2. `TransactionResponse` gains the optional `conversion` (additive; absent in the rest).
- **Acceptance criteria:**
  - [x] WebMvc tests for the 201 (with `conversion`), 404 (unknown quote) and 422 (expired) responses.

### [x] T14 — OpenAPI 2.6.0 (~10 min)

- **Side:** back
- **Layer:** docs
- **Files:** `docs/api/openapi.yaml`, `docs/api/CHANGELOG.md`
- **Depends on:** T13
- **What to do:**
  1. Both paths, `QuoteRequest`, `CurrencyQuote`, `ConvertedDepositRequest`, the optional `conversion` in `Transaction`.
  2. Add the 503 response, examples (#110) and the style guide (#109).
  3. Bump `info.version` to 2.6.0 (minor, ADR 0014).
- **Acceptance criteria:**
  - [x] `npx @redocly/cli lint docs/api/openapi.yaml` without errors.
  - [x] `node scripts/contract-test.mjs` passes (fake provider).

### [x] T15 — Web: currency selector and quote panel (~10 min)

- **Side:** web
- **Layer:** adapter.in
- **Files:** `CurrencyQuoteWebController.java`, `QuoteForm.java`, account detail template (deposit form + `fragments/currency-quote`), `messages*.properties`, controller test
- **Depends on:** T0
- **What to do:**
  1. The deposit form gets a currency selector (account currency first; USD, GBP, CHF).
  2. With the account currency it posts the usual deposit. With another currency it posts `POST /accounts/{id}/currency-quotes` (htmx), which shows the quote panel:
     - The original and converted amounts.
     - The rate with its date, and the margin.
     - The expiry.
     - «Aceptar» and «Cancelar».
  3. Domain errors go on the form (same pattern as `DepositWebController`).
- **Acceptance criteria:**
  - [x] Controller tests with a stub of the input port: panel shown, unsupported currency message, provider unavailable message.
  - [x] `TemplatesTextTests` and `TemplatesCspTests` stay green.

### [x] T16 — Web: accept the quote (~10 min)

- **Side:** web
- **Layer:** adapter.in
- **Files:** `CurrencyQuoteWebController.java`, templates, `messages*.properties`, controller test
- **Depends on:** T15
- **What to do:**
  1. `POST /accounts/{id}/converted-deposits` with the `quoteId` → notice "Ingresados X € (Y £ al tipo Z)" and the detail refreshed (htmx and PRG without htmx).
  2. Expired / already redeemed → message with a «Volver a cotizar» button.
- **Acceptance criteria:**
  - [x] Controller tests: accepted, expired, already redeemed.

### [x] T17 — Web: countdown and conversion in the history (~10 min)

- **Side:** web
- **Layer:** adapter.in
- **Files:** `static/js/quote-countdown.js`, account detail template, `WebFormat.java` if needed, test
- **Depends on:** T15
- **What to do:**
  1. Countdown in a static script (no inline script; CSP ADR 0025) that disables «Aceptar» when the quote expires (the server still decides: R35).
  2. The transaction list shows the original amount and the rate of a converted deposit.
- **Acceptance criteria:**
  - [x] Template test: a converted deposit shows its original amount.
  - [x] Without JavaScript the panel still works: the server rejects an expired quote.

### [x] T18 — End-to-end test (~10 min)

- **Side:** both
- **Layer:** tests
- **Files:** `ForeignCurrencyDepositIntegrationTests.java`
- **Depends on:** T14, T16, T17
- **What to do:**
  1. With the fake provider and an adjustable clock:
     - Quote 100 GBP, deposit, check the balance and the transaction.
     - Quote again, advance 31 s, check the 422.
- **Acceptance criteria:**
  - [x] The test is green within `./mvnw verify`.

### [x] T19 — Documentation and status (~10 min)

- **Side:** both
- **Layer:** docs
- **Files:** `docs/adr/0032-exchange-rate-provider.md`, `docs/arquitectura/threat-model.md`, `docs/dominio/glosario.md`, `docs/arquitectura/fase-2-hexagonal.md`, `docs/contracts/foreign-currency-deposit.md`, `docs/ia/*`
- **Depends on:** T18
- **What to do:**
  1. ADR 0032 records the external provider:
     - Frankfurter/ECB, daily rates, no key and no secret.
     - Timeout and 503.
     - Fake provider by default.
     - Margin and validity as policy.
  2. Threat model: a new external call (outbound trust boundary, unavailability, a tampered response → rate > 0 check).
  3. Glossary: the terms (exchange rate, quote, margin, applied rate, expiry, converted deposit) and R33-R37 with their tests.
  4. Add the adapter to the phase-2 table, and update `estado-del-proyecto.md`, `decisiones.md`, `pendientes.md` and `historial.md`.
- **Acceptance criteria:**
  - [x] The documents are in English; the CI status check passes.

### [x] T20 — Fixes from the review (~15 min)

- **Side:** both (lead)
- **Layer:** domain · tests · docs
- **Files:** `CurrencyQuote.java`, `QuoteAmountTooSmallException.java`, `ExchangeRate.java`, `CurrencyQuoteWebController.java`, `messages*.properties`, their tests, `ForeignCurrencyDepositIntegrationTests.java`, `openapi.yaml`, `CHANGELOG.md`, contract, glossary
- **Depends on:** T19
- **What to do:**
  1. A quote whose converted amount rounds to zero is rejected when issued (`QuoteAmountTooSmallException`, 422), not when accepted.
  2. `ExchangeRate` keeps at most 12 decimals, as `numeric(24, 12)`, so a stored quote is reconstituted as issued.
  3. End-to-end test of two simultaneous accepts of one quote (R36).
  4. The web only catches `InvalidValueException` when building the quote command.
- **Acceptance criteria:**
  - [x] Tests red first and then green; the concurrency test fails when `redeem` does not mark the quote as used.
  - [x] The minor findings are in `pendientes.md`.

## Global acceptance criteria

**Specific:**

- [x] A customer can quote and pay 100 GBP into a EUR account, and the deposit uses the quoted rate even if the market moves.
- [x] An expired or already-redeemed quote is rejected (422) and leaves no transaction.
- [x] The transaction shows the original amount and the applied rate (REST and web).
- [x] With the provider down, the quote answers 503 (REST) or a clear message (web), and nothing else breaks.
- [x] No test calls the real Internet; `prod` uses Frankfurter.

**Fixed:**

- [x] All tasks and their criteria are checked.
- [x] `./mvnw verify` ends in `BUILD SUCCESS` (JUnit + ArchUnit).
- [x] `./mvnw spring-boot:run` starts and `GET /actuator/health` returns `{"status":"UP"}`.
- [x] The phase architecture is respected (hexagonal: dependencies point to the hexagon), verified by ArchUnit.
- [x] The domain only depends on the JDK (rule D1, which also rejects Lombok; ADR 0009 and 0026), verified by ArchUnit.
- [x] New tests follow `src/test/CLAUDE.md` (method name in English camelCase + `@DisplayName` in Spanish).
- [x] No dependencies added beyond the planned ones (or justified in an ADR): the JDK `HttpClient` and the existing Jackson only.
- [x] `docs/api/openapi.yaml` reflects the API with `info.version` 2.6.0 and an entry in `docs/api/CHANGELOG.md`, `npx @redocly/cli lint docs/api/openapi.yaml` has no errors and `node scripts/contract-test.mjs` passes.
- [x] Any new business term is in `docs/dominio/glosario.md`.
- [x] Documentation written or changed by this plan is in English.
- [x] Project status updated: issue status and next step in `docs/ia/estado-del-proyecto.md` (kept short), new decisions in `decisiones.md`, pending items in `pendientes.md` and a row in `historial.md`.

## Risks and open questions

- **Where quotes live:**
  - Proposed: in the database (T9), consistent with #150 and safe across restarts.
  - Alternative: in memory with a TTL (simpler, but lost on restart and wrong with several instances).
- **Margin and validity:** 0.5 % and 30 s are proposals; they are properties, so changing them later costs nothing.
- **Supported currencies on the web:** USD, GBP and CHF in the selector; the API accepts any ISO code and the provider decides.
- **Daily rates:** Frankfurter publishes the ECB rate once a working day (none at weekends), so the "fluctuation" is per day. The quote shows the rate date so the customer knows. An intraday provider would be another adapter (needs a key: a secret and an ADR).
- **Two aggregates in one transaction** (quote + account), as in the transfer; it is accepted on purpose and recorded in the ADR.
- **Frankfurter's base URL** may have changed (`api.frankfurter.app` vs `api.frankfurter.dev/v1`): T8 checks it and keeps it configurable.
- **Size:** 19 tasks. If the user prefers, it can be split into two PRs: back + REST (T0-T14) and web (T15-T18).
