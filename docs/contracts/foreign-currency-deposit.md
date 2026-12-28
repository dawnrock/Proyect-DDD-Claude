# Contract: foreign-currency deposit with an exchange-rate quote

- **Issue:** [#257](https://github.com/dawnrock/Proyect-DDD-Claude/issues/257) · **Plan:** on the issue (removed from `docs/plans/`; in the git history)
- **Status:** frozen at `27da7c3`
- **Agreed by:** backend-dev, web-dev (rounds: 1; both agreed with changes that did not conflict; the teammates could not message each other, so the lead merged both reviews and settled their questions)

Builds on the frozen contracts of #6 (`deposits-withdrawals.md`), #7 (`money-transfers.md`) and #224 (`internationalization.md`): `Caller`, `TransactionSummary`, `AccountNotFoundException`, the web 404 advice, `ErrorMessages` and the `ProblemDetail` with `code` are reused as they are. R4 is unchanged: an account only moves money in its own currency; the conversion happens **before** the deposit.

## Application service

Phase 2: a new input port `ForeignCurrencyDepositCommands`, implemented by `ForeignCurrencyDepositService` (no Spring annotations; `config` builds it in T11).

```java
public interface ForeignCurrencyDepositCommands {
    // Loads the account (ownership, ADR 0008), asks the market rate, applies the margin, saves the quote (own aggregate)
    CurrencyQuoteSummary quote(Caller caller, QuoteDepositCommand command);
    // One unit of work: loads the account and the quote, redeems the quote with the Clock, deposits the converted
    // amount, saves both. The returned transaction carries `conversion`
    TransactionSummary deposit(Caller caller, ConvertedDepositCommand command);
}
```

Order of the checks in `quote`: load the account with ownership (404) → R34, source currency = account currency (422) → provider (unknown pair 422, unavailable 503). A foreign account never reaches the provider.

A quote is **single use** and lives in the database (`currency_quote`), so it survives a restart. **Concurrency (R36):** `currency_quote` has a `@Version` column (optimistic locking) and the redemption happens in the same unit of work as the deposit. The persistence adapter saves the quote with a flush and turns an `OptimisticLockingFailureException` into `QuoteAlreadyRedeemedException`, so the loser of two simultaneous accepts gets a 422 and the whole unit of work rolls back (no retry: a retry would find the quote redeemed anyway).

**Rounding:** `appliedRate` is rounded first (8 decimals, `HALF_DOWN`) and `convertedAmount = originalAmount × appliedRate` rounded `HALF_UP` to the account currency's digits, so the figures the customer sees add up. A converted `Transaction` keeps its conversion (R37) in new nullable columns of `account_transaction` (same Flyway migration as `currency_quote`). Expired quotes are not cleaned up by a job (out of scope). The margin (`0.005`) and the validity (`30s`) are bank policy, read by `config` from `app.exchange-rates.*` and handed to `CurrencyQuoteFactory`. Time comes from the `Clock` bean.

## Commands (input)

| Command (`record`) | Field | Type | Required | Rules |
| ------------------ | ----- | ---- | -------- | ----- |
| `QuoteDepositCommand` | `accountId` | `UUID` | yes | |
| | `amount` | `BigDecimal` | yes | positive after rounding to the **source** currency's digits, at most `999999999.99` (`CommandValidation.requireValidMovement`, same codes as a deposit) |
| | `currency` | `String` | yes (no default) | valid ISO 4217 code (`error.currency.invalid` otherwise). Being the account's currency, or a pair the provider does not know, is a business rule (R34): the domain rejects it |
| `ConvertedDepositCommand` | `accountId` | `UUID` | yes | |
| | `quoteId` | `UUID` | yes | |

Violations throw `InvalidValueException` (an `IllegalArgumentException`) when the command is built: REST 400, web message on the form. Presentation validates first (`@NotNull`, `@Positive`, `@Pattern("[A-Z]{3}")`).

## Views (output)

| View (`record`) | Field | Type | Notes |
| --------------- | ----- | ---- | ----- |
| `CurrencyQuoteSummary` | `id` | `UUID` | id of the quote, sent back to accept it |
| | `accountId` | `UUID` | |
| | `originalAmount` | `BigDecimal` | in the source currency, rounded to its digits |
| | `originalCurrency` | `String` | ISO 4217 |
| | `convertedAmount` | `BigDecimal` | what will be deposited, in the account's currency, rounded `HALF_UP` to its digits (R12) |
| | `accountCurrency` | `String` | ISO 4217 |
| | `marketRate` | `BigDecimal` | provider rate: units of the account currency per unit of the source currency |
| | `margin` | `BigDecimal` | fraction (`0.005` = 0.5 %) |
| | `appliedRate` | `BigDecimal` | `marketRate × (1 − margin)`, 8 decimals, `HALF_DOWN` |
| | `rateDate` | `LocalDate` | day of the market rate (ECB rates are daily) |
| | `quotedAt` | `Instant` | informative |
| | `expiresAt` | `Instant` | from this instant on the quote cannot be used (R35) |
| `ConversionSummary` | `originalAmount` | `BigDecimal` | amount handed in, source currency |
| | `originalCurrency` | `String` | |
| | `appliedRate` | `BigDecimal` | |
| `TransactionSummary` (existing) | `conversion` (new, last component) | `Optional<ConversionSummary>` | present only on a converted deposit; `amount`/`currency` stay those of the account. `TransactionSummary.of(...)` keeps building one without it |

Views never expose domain aggregates or entities. Every account detail (`AccountDetails.transactions`) carries the conversion of its converted deposits, so the history can show it.

## Errors

| Exception | When | Web (what the user sees) | REST (status + `ProblemDetail.title`, `code`) |
| --------- | ---- | ------------------------ | --------------------------------------------- |
| `AccountNotFoundException` (application) | unknown account, or not the caller's | 404 page | 404 `Recurso inexistente`, `error.account.not-found` |
| `CurrencyQuoteNotFoundException` (application, a `NotFoundException`) | unknown quote, or one of another account | message on the quote panel with «Volver a cotizar» | 404 `Recurso inexistente`, `error.currency-quote.not-found` |
| `QuoteExpiredException` (domain) | redeemed at or after `expiresAt` (R35) | message with «Volver a cotizar» | 422 `Regla de negocio incumplida`, `error.currency-quote.expired` |
| `QuoteAlreadyRedeemedException` (domain) | quote already used (R36) | message with «Volver a cotizar» | 422, `error.currency-quote.redeemed` |
| `UnsupportedCurrencyPairException` (domain) | only in `quote`: source currency = account currency, or a pair the provider does not know (R34). `deposit` never throws it (the pair was checked when quoting) | message on the deposit form | 422, `error.currency-pair.unsupported` |
| `QuoteAmountTooSmallException` (domain, added after the review) | only in `quote`: the amount converts to zero in the account's currency (R34) | message on the deposit form | 422, `error.currency-quote.too-small` |
| `ExchangeRateUnavailableException` (domain.model, **not** a `DomainException`; `Translatable`) | provider timeout, I/O or 5xx | message on the deposit form («inténtalo más tarde») | **503** `Servicio no disponible`, `error.exchange-rate.unavailable`; no `Retry-After` (the provider does not give one) |
| `InvalidValueException` from a command / Bean Validation | amount missing, ≤ 0 or too large; malformed or unknown currency | field error on the form | 400 `Petición no válida` (+ `errors`) |

The keys of these five new codes are already in the four `messages*.properties` (es, en, ca, eu) with this contract. `ExchangeRateUnavailableException` needs its own `@ExceptionHandler` in `RestExceptionHandler` (it is not a `DomainException`, so the generic 422 handler does not catch it). `QuoteExpiredException`, `QuoteAlreadyRedeemedException` and `UnsupportedCurrencyPairException` are `DomainException`s; `ExchangeRateUnavailableException` is not. The web catches both classes (and `CurrencyQuoteNotFoundException` on accept, which `WebExceptionHandler` would otherwise turn into the 404 page) and shows `ErrorMessages.of(e)`. A manipulated `POST /accounts/{id}/deposits` in another currency is still rejected by R4 (`CurrencyMismatchException`) and shown on the form.

## REST (fragment of `docs/api/openapi.yaml`, version 2.6.0)

| Method and path | Request | Response |
| --------------- | ------- | -------- |
| `POST /api/accounts/{id}/currency-quotes` | `QuoteRequest` (`amount`, `currency`) | 201 + `CurrencyQuote`; 400; 401; 404; 415; 422; 503 |
| `POST /api/accounts/{id}/converted-deposits` | `ConvertedDepositRequest` (`quoteId`) | 201 + `Transaction` with `conversion`; 400; 401; 404; 415; 422 |

There is no `GET` of a quote (out of scope), so the 201 has **no `Location`** (the other 201s with `Location` point to resources that can be read). backend-dev writes this into `docs/api/openapi.yaml` in T14, with examples, `'503': {$ref: '#/components/responses/ServiceUnavailable'}` on `POST /currency-quotes`, the new 503 row in the status table of `info.description` (today it only lists the Auth0 one), `info.version` 2.6.0 and the changelog entry.

```yaml
# components.schemas
QuoteRequest:
  type: object
  required: [amount, currency]
  properties:
    amount:
      type: number
      minimum: 0.005
      maximum: 999999999.99
      description: Amount in the source currency, rounded half-up to its digits.
      examples: [100.00]
    currency:
      type: string
      pattern: '^[A-Z]{3}$'
      description: ISO 4217 source currency. The account's own currency, or one the provider does not publish, fails with 422.
      examples: [GBP]
CurrencyQuote:
  type: object
  required: [id, accountId, originalAmount, originalCurrency, convertedAmount, accountCurrency,
             marketRate, margin, appliedRate, rateDate, quotedAt, expiresAt]
  properties:
    id: {type: string, format: uuid}
    accountId: {type: string, format: uuid}
    originalAmount: {type: number, examples: [100.00]}
    originalCurrency: {type: string, examples: [GBP]}
    convertedAmount: {type: number, examples: [116.42]}
    accountCurrency: {type: string, examples: [EUR]}
    marketRate: {type: number, examples: [1.17]}
    margin: {type: number, description: Fraction, 0.005 is 0.5 %., examples: [0.005]}
    appliedRate: {type: number, examples: [1.16415]}
    rateDate: {type: string, format: date}
    quotedAt: {type: string, format: date-time}
    expiresAt: {type: string, format: date-time}
ConvertedDepositRequest:
  type: object
  required: [quoteId]
  properties:
    quoteId: {type: string, format: uuid}
Conversion:
  type: object
  required: [originalAmount, originalCurrency, appliedRate]
  properties:
    originalAmount: {type: number, examples: [100.00]}
    originalCurrency: {type: string, examples: [GBP]}
    appliedRate: {type: number, examples: [1.16415]}
# Transaction gains an optional property (omitted when absent, like counterpartAccountNumber):
#   conversion: {$ref: '#/components/schemas/Conversion'}
# components.responses
ServiceUnavailable:
  description: The exchange-rate provider cannot answer right now; try again later.
  content:
    application/problem+json:
      schema: {$ref: '#/components/schemas/ProblemDetail'}
```

REST records (adapter side, owned by backend-dev): `QuoteRequest(BigDecimal amount, String currency)`, `CurrencyQuoteResponse` (`@JsonPropertyOrder` as above), `ConvertedDepositRequest(UUID quoteId)`, `TransactionResponse` + optional `conversion`.

## Screens (web)

| Path | Uses | Shows |
| ---- | ---- | ----- |
| `GET /accounts/{id}` (existing) | `CheckingAccountQueries` | the deposit form gains a currency select: `AccountDetails.currency()` first, then a web-only list `DEPOSIT_CURRENCIES` (USD, GBP, CHF); the shared `AccountDetailView.CURRENCIES` of the other forms does not change. The transaction list shows, for a converted deposit, the original amount and the applied rate |
| `POST /accounts/{id}/deposits` (existing) | `MoneyMovementCommands.deposit` | unchanged: used when the currency is the account's |
| `POST /accounts/{id}/currency-quotes` (new, `CurrencyQuoteWebController`) | `quote(...)` | with htmx: the `fragments/currency-quote` panel (original and converted amounts, applied rate with its date, margin as a percentage, expiry with a countdown, «Aceptar» and «Cancelar»); without htmx: the detail page (200) with the panel in the model. Validation or domain errors: back to the form with the message |
| `POST /accounts/{id}/converted-deposits` (new) | `deposit(...)` with `quoteId` | the accept form carries `quoteId` plus, as web-only hidden fields, the source `amount` and `currency`, so «Volver a cotizar» repeats `POST /currency-quotes` without retyping. Success: notice `notice.deposit.converted` «Ingresados X € (Y £ al tipo Z)», from `amount`/`currency` and `conversion()`, and the refreshed detail (htmx fragment, or PRG without htmx); expired / redeemed / not found: the detail (no redirect, a flash would lose the context) or the htmx fragment with the message and «Volver a cotizar» |

The form posts to `/deposits` or `/currency-quotes` depending on the chosen currency: the web decides by comparing with the account currency (no extra call). The countdown is a static script (`static/js/quote-countdown.js`, delegated events on `document` so it works after an htmx swap; no inline script, `style=` or `on*=`, CSP ADR 0025) that only disables «Aceptar»; the server always decides (R35). It does not compare `expiresAt` with the browser clock: `CurrencyQuoteWebController` computes the remaining seconds with the `Clock` bean and writes them in `data-seconds`; without JavaScript the expiry time is shown in the display time zone. `WebFormat` gains `rate(BigDecimal)` (up to 8 decimals) and `percent(BigDecimal)` (`0.005` → «0,5 %»), by language. web-dev adds the web keys (panel, buttons, selector, notice) to the four bundles; backend-dev does not reuse them. Every visible text goes through `messages*.properties` (ADR 0029). Dates are shown in the display time zone (`app.display-time-zone`, #238).

## Changes

<!-- Each renegotiation: date, who asked, what changed and why. -->

- 2026-12-06, review round 1 (before freezing). backend-dev: no `Location` on the quote's 201 (there is no `GET`); optimistic locking on the quote and translation to `QuoteAlreadyRedeemedException` (R36 under concurrency); no `Retry-After` on the 503; the 503 in the OpenAPI status table; `UnsupportedCurrencyPairException` only in `quote`; order of the checks; rounding of the applied rate first. web-dev: separate list of deposit currencies; which exceptions the web catches; hidden fields for «Volver a cotizar»; countdown from the server `Clock`; `WebFormat.rate/percent`; the `notice.deposit.converted` key; behaviour without htmx; CSP. The lead accepted all of them; none needed a second round.
- 2026-12-06, implementation notes (no renegotiation; the behaviour seen by the other side is the contract's). backend-dev: the 503 lives in its own `ExchangeRateRestExceptionHandler` and the new beans in `ForeignCurrencyDepositConfiguration`, not in `RestExceptionHandler` and `DomainConfiguration`, to stay under PMD's coupling threshold; `TransactionResponse` gains `conversion` as its last, nullable component. web-dev: the quote form reuses `MovementForm` (`depositForm`) instead of a `QuoteForm`; `ConvertedDepositForm` carries `quoteId`, `amount` and `currency`; `WebFormat` also gains `date` and `time`.
- 2026-12-06, after the `revisor-ddd` review (the lead, before any PR): a quote whose converted amount rounds to zero was issued and then failed on accept; `CurrencyQuote` now rejects it with `QuoteAmountTooSmallException` (`DomainException`, 422, `error.currency-quote.too-small`). Both sides already handle any `DomainException` in `quote`, so neither needed a change. `ExchangeRate` keeps at most 12 decimals (`numeric(24, 12)`), so a stored quote is reconstituted as it was issued.
