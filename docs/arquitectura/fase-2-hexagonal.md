# Phase 2 · Hexagonal architecture (`Hexagonal` branch)

![Hexagonal architecture: the domain in the centre, the application around it with its ports, input adapters on the left (REST, web, CLI) and output adapters on the right (persistence, events, tax agency); config connects ports and adapters](img/hexagonal.svg)

This is the **state at the end of phase 2**, marked with the `v2-hexagonal` tag (#23); work continues on the `Hexagonal` branch. How it compares with phase 1: [layers vs hexagonal](comparativa-capas-hexagonal.md).

The domain sits in the centre; the application surrounds it and exposes the input ports. Adapters on the left **use** those ports, and adapters on the right **implement** the output ports the domain declares: on both sides the dependency points inwards. Decided in [ADR 0006](../adr/0006-hexagonal-architecture.md).

## Package structure

At the end of the phase:

```
com.dawnrock.ddd
├── adapter
│   ├── in
│   │   ├── cli           DomainModelRunner
│   │   ├── rest          REST API
│   │   ├── scheduler     SegmentReviewScheduler (daily segment review), GeneralLedgerRevaluationScheduler (daily revaluation)
│   │   └── web           Thymeleaf + Bootstrap, htmx, Motion (ADR 0016, 0025)
│   └── out
│       ├── event         OutboxDomainEventPublisher, OutboxRelay, OutboxFailedEvents (outbox, ADR 0021)
│       ├── exchangerate  FakeExchangeRateProvider, FrankfurterExchangeRateProvider (exchange rates, ADR 0032)
│       ├── persistence   JpaCheckingAccountRepository, JpaCustomerRepository, JpaAccountOwnershipRepository,
│       │                 JpaCustomerOwnershipRepository, JpaCurrencyQuoteRepository, JpaJournalEntryRepository,
│       │                 DatabaseAccountNumberSequence,
│       │                 TransactionalUnitOfWork (#150)
│       ├── taxagency     FakeTaxAgencyIncomeVerifier
│       └── telegram      TelegramSecurityAlerts, TelegramDeliveryAlerts (alerts, ADR 0031, 0021)
├── application           application services and input ports
│   └── listener          domain event consumers
├── config                DomainConfiguration
└── domain
    ├── model             model and output ports
    └── service           MoneyTransferService
```

## Rules

| | Input side | Output side |
| - | - | - |
| Port | `application` (what the application offers) | `domain.model` (what it needs) |
| Adapter | uses the port | implements the port |

- Dependencies always point into the hexagon; adapters do not know each other.
- The core carries no Spring annotations: `config` builds it and hands it its adapters, which it receives by their port types (it imports no class of `adapter.out`). The only exception is `@EventListener` on the event consumers.
- Output adapters: persistence (JPA), the event outbox, the exchange rates (Frankfurter in production, a fixed table elsewhere) and the Telegram alerts are real; the tax agency is simulated.
- Checked by `HexagonalArchitectureTests` (ArchUnit, #22), which replaced the provisional `LayeredArchitectureTests` (the phase-1 rules live on in the `Monolithic` branch). Its backbone is `onionArchitecture()`:

  | Ring | Packages |
  | ---- | -------- |
  | Domain model (and output ports) | `domain.model` |
  | Domain services | `domain.service` |
  | Application services (input ports, ownership port, listeners) | `application` |
  | Adapters, one per technology, that do not know each other | `adapter.in.cli`, `adapter.in.rest`, `adapter.in.web`, `adapter.in.scheduler`, `adapter.out.persistence`, `adapter.out.event`, `adapter.out.exchangerate`, `adapter.out.taxagency`, `adapter.out.telegram` |

  The shared security support in the root of `adapter.in`, `config` and the boot class sit outside the rings. Explicit rules complete the onion: output adapters only implement ports of the hexagon and know `application` only through interfaces; input ports (`*Commands`, `*Queries`) are interfaces and nobody but `application` and `config` uses a service that implements an input port, and those services are `*Service` classes of `application` (#174); input adapters only know the domain's errors (`DomainException` and its subclasses, `InvalidValueException` and the `Translatable` interface they share; D4 as amended in #224, ADR 0029); nobody outside `adapter.in` depends on it, and its shared security support does not know `cli`, `rest` or `web`; only `adapter.out` knows the output adapters; nobody depends on `config`; only adapters and `config` depend on Spring web, HTTP, MVC or data; the core does not depend on Spring (except `@EventListener` in `application.listener`); the domain only depends on the JDK and has no public setters; data carriers are records (ADR 0028); the ADR 0008 security rules; every class belongs to the hexagon, an adapter or `config`. `DomainIsolationTests` (both phases) and `AdapterTestIsolationTests` (test code, #21) complete them.

## Security (#231, ADR 0030)

The [threat model](threat-model.md) gathers the security design of this phase:
- the assets, actors and trust boundaries, with a data-flow diagram;
- the STRIDE threats of each flow, each with its measure (ADR, class or ArchUnit rule) or its accepted or open status.

A pull request that changes authentication, authorisation, an external call, a secret or a trust boundary updates it.

## Persistence (#150, ADR 0019)

PostgreSQL managed by Neon in production (`prod` profile, credentials from `SPRING_DATASOURCE_*`), H2 in PostgreSQL mode locally and in the tests (one database per Spring test context). The schema is versioned with Flyway (`src/main/resources/db/migration`) and Hibernate only validates it. JPA entities are not the aggregates: the adapters translate, and they rebuild aggregates with `reconstitute(...)`, which checks that the stored state is coherent (the balance matches the approved transactions) and records no events. Only `adapter.out.persistence` may call it (`onlyPersistenceReconstitutesAggregates`). The in-memory adapters are test doubles in `src/test`.

## How adapters are tested

Each adapter is tested without the hexagon (#21). `AdapterTestIsolationTests` (ArchUnit over the test code) forbids `@SpringBootTest` in any input-adapter test; the full-context tests live in the root package (`DddLabApplicationTests`, `DemoProfileTests`, `ProdProfileTests`, `PersistenceRestartTests`).

| Adapter | How | Test class |
| ------- | --- | ---------- |
| REST controllers | `@WebMvcTest` with the input ports they use (`AccountOpeningCommands`, `MoneyMovementCommands`, `CheckingAccountQueries`) mocked (`@MockitoBean`) | `AccountControllerTests`, `TransferControllerTests`, `RestExceptionHandlerTests` |
| Web controllers | `@WebMvcTest` naming only the controllers each test reaches, with the ports mocked through `AccountWebTestSupport` (#177) | `AccountListControllerTests`, `AccountDetailControllerTests`, `DepositWebControllerTests`, `WithdrawalWebControllerTests`, `TransferWebControllerTests`, `AccountNumberWebControllerTests`, `OpenAccountWebControllerTests`, `AnotherAccountWebControllerTests`, `AccountFormsAccessibilityTests`, `WebSecurityTests` |
| CLI runner | the real application services with the in-memory test doubles (`ApplicationServicesFixture`), without Spring | `DomainModelRunnerTests` |
| Persistence (JPA) | port contracts (`*Contract`) against H2 in PostgreSQL mode, in a minimal shared Spring context (`JpaTestDatabase`: Flyway, JPA and Spring Data, each port call in its own transaction); not `@DataJpaTest`, because the contracts' `@Nested` classes would get the context of the contract (#150) | `JpaCheckingAccountRepositoryTests`, `JpaCustomerRepositoryTests`, `Jpa*OwnershipRepositoryTests`, `DatabaseAccountNumberSequenceTests`, `TransactionalUnitOfWorkTests`, `CheckingAccountMapperTests` |
| Persistence (test doubles) | the same contracts over the in-memory doubles, which live in `src/test` and feed the fast tests of `application` through `PersistenceTestAdapters` (ADR 0019, option C) | `InMemoryCheckingAccountRepositoryTests`, `InMemoryAccountOwnershipRepositoryTests`, `InMemoryAccountNumberSequenceTests`, `InMemoryUnitOfWorkTests` |
| Events | the outbox adapter on a minimal JPA context (`OutboxTestDatabase`, like `JpaTestDatabase`): the publisher writes inside the transaction, the relay delivers, retries and cleans up with a mocked `ApplicationEventPublisher`; full-context checks for a failing consumer and a restart (#165) | `OutboxDomainEventPublisherTests`, `OutboxRelayTests`, `DomainEventTypesTests`, `OutboxDeliveryTests`, `OutboxRestartTests` |
| Tax agency | the fake on its own | `FakeTaxAgencyIncomeVerifierTests` |

Error paths of every endpoint, all with the ports mocked. With the ports mocked, an account that does not exist and one that belongs to someone else are the same case for the adapter: the service throws `AccountNotFoundException` for both (ADR 0008), and the ownership rule is tested in `AccountOwnershipTests`:

| Endpoint | 404 | 422 | 400 |
| -------- | --- | --- | --- |
| `POST /api/accounts` | n/a | minimum deposit, duplicate number | field errors (and 403 for non-admins); malformed JSON in `RestExceptionHandlerTests`, shared by every endpoint |
| `GET /api/accounts` | n/a | n/a | n/a (no error path) |
| `GET /api/accounts/{id}` | `AccountNotFoundException` | n/a | malformed UUID |
| `POST /api/accounts/{id}/deposits`, `/withdrawals` | `AccountNotFoundException` | currency mismatch | amount, malformed or unknown currency |
| `POST /api/transfers` | source and target not found | same account, currency mismatch | IBAN, amount |
| Web (detail and its deposit, withdrawal and transfer forms; open account) | custom 404 page | 200: form with the domain message | 200: form with the field error (and 403 page) |

## Class → role

State at the end of the phase: adapters behind input and output ports, domain events stored in the outbox with their aggregate and delivered by a scheduled relay (#165, ADR 0021), accounts opened through the factory, demo data as a CLI input adapter, core built in `config` without Spring annotations.

| Class | Package | Role in the architecture |
| ----- | ------- | ------------------------ |
| `AccountController`, `TransferController` | `adapter.in.rest` | Input adapter (REST): HTTP ↔ commands and views; uses the input ports only |
| `RestExceptionHandler` | `adapter.in.rest` | Input adapter: domain and application errors → `ProblemDetail` |
| `OpenAccountRequest`, `MovementRequest`, `TransferRequest`, `*Response` | `adapter.in.rest` | REST DTOs (records: requests with Bean Validation, responses with their JSON order fixed); the open-account request carries the holder's NIF |
| `ApiSecurityConfig` | `adapter.in.rest` | Input adapter: security chain of `/api/**` (JWT Bearer tokens since #122, ADR 0015; HTTP Basic before) |
| `TokenController`, `AccessTokenIssuer`, `JwtSupport`, `JwtProperties` | `adapter.in.rest` | Input adapter (REST, #122): public `POST /api/auth/token` checks the credentials and issues an HS256 JWT; the decoder validates it on every call |
| `AccountListController`, `AccountDetailController`, `DepositWebController`, `WithdrawalWebController`, `TransferWebController`, `AccountNumberWebController`, `OpenAccountWebController`, `AnotherAccountWebController`, `LoginController`, `AccessDeniedController` | `adapter.in.web` | Input adapter (web): screens and forms, one controller per use case (#177); each uses only the input ports it needs |
| `AccountDetailView` | `adapter.in.web` | Shared component (#177): renders the account detail, or only its panel for htmx (#125), and the notice after an operation (Post/Redirect/Get without htmx); also tells whether the caller is a customer |
| `SignUpController`, `SignUpForm`, `AnotherAccountForm` | `adapter.in.web` | Input adapter (web, #103): `/login` with two doors, the three-step public sign-up (`/signup`), signing in after it, and "Abrir otra cuenta" |
| `CustomerController`, `SignUpRequest` | `adapter.in.rest` | Input adapter (REST, #103): public `POST /api/customers` |
| `CustomerRegistration`, `UsernameTakenException` | `adapter.in` | Support shared by the input adapters (#103, ADR 0012): checks the username, calls `signUp`, creates the `USER` in the `UserDetailsManager` and links the Auth0 identity, all in one `UnitOfWork` (#285, ADR 0019; the only input adapter that uses that output port); credentials never reach the core |
| `MovementForm`, `OpenAccountForm`, `TransferForm` | `adapter.in.web` | Web forms; the open-account form asks for the holder's NIF |
| `WebExceptionHandler`, `WebModelAdvice`, `WebFormat` | `adapter.in.web` | Web support: 404 page, common model attributes, formatting (amounts, shortened IBAN, segment label) |
| `WebSecurityConfig` | `adapter.in.web` | Input adapter: fallback security chain (form login) |
| `SecuritySupport`, `CurrentCaller`, `SecurityUsersProperties` | `adapter.in` | Support shared by the input adapters: authenticated user → `Caller` |
| `UserStore` | `adapter.in` | Support shared by the input adapters (#150): the Spring Security users in the database (`JdbcUserDetailsManager`); creates or updates the configured users at startup. The `@WebMvcTest`s import `TestUsers` (in memory) instead |
| `SegmentLabels` | `adapter.in` | Support shared by the input adapters: Spanish label of a segment code, used by the web (`WebFormat.segment`) and the CLI trace (#77) |
| `JpaCheckingAccountRepository` | `adapter.out.persistence` | Output adapter (JPA, package-private, #150): implements `CheckingAccountRepository`; the holder is embedded in the account row, the transactions have their own table; `CheckingAccountMapper` rebuilds the aggregate with `reconstitute(...)` |
| `JpaCustomerRepository` | `adapter.out.persistence` | Output adapter (JPA, package-private, #150): implements `CustomerRepository`, one customer per document (R30, unique index) |
| `JpaAccountOwnershipRepository`, `JpaCustomerOwnershipRepository` | `adapter.out.persistence` | Output adapters (JPA, package-private, #150): implement `AccountOwnershipRepository` (ADR 0008) and `CustomerOwnershipRepository` (one username per customer, R30) |
| `DatabaseAccountNumberSequence`, `MonABankIbans` | `adapter.out.persistence` | Output adapter (package-private, #150): implements `AccountNumberSequence` over the database sequence `account_number_seq`, so numbers survive a restart; `MonABankIbans` computes the IBAN (entity `9999`, branch `0001`) |
| `TransactionalUnitOfWork` | `adapter.out.persistence` | Output adapter (package-private, #150): implements `UnitOfWork` as a database transaction inside one fair lock (#78), so a failed use case is rolled back |
| `OutboxDomainEventPublisher` | `adapter.out.event` | Output adapter (package-private, #165, ADR 0021): implements `DomainEventPublisher` by storing each event in the `domain_event_outbox` table, in the transaction of its aggregate |
| `OutboxRelay` | `adapter.out.event` | Scheduled relay (#165): delivers pending outbox events in order to the `@EventListener`s through Spring's `ApplicationEventPublisher`, at least once, with growing waits between attempts (#298); cleans up old published events daily |
| `OutboxFailedEvents`, `FailedEventAlerter` | `adapter.out.event` | Undelivered events (package-private, #298): the first implements the `FailedEvents` port of `application` over the outbox table; the second decides when the relay alerts through `DeliveryAlerts` (once per pass, then a silence) |
| `FailedEventService`, `FailedEventQueries`, `FailedEventCommands` | `application` | Shows the undelivered events and puts them back in the queue (#298, input ports); administrator only |
| `DomainEventTypes` | `adapter.out.event` | Registry of the outbox: logical event name ↔ event class, and their JSON with Jackson |
| `FakeTaxAgencyIncomeVerifier` | `adapter.out.taxagency` | Output adapter (simulated, package-private): implements `IncomeVerifier` with a fixed table |
| `FakeExchangeRateProvider`, `FrankfurterExchangeRateProvider`, `ExchangeRateProperties` | `adapter.out.exchangerate` | Output adapters (#257, ADR 0032): implement `ExchangeRateProvider`. The fake one (default, `app.exchange-rates.provider=fake`) has a fixed USD/GBP/CHF → EUR table; Frankfurter (`prod`) reads the ECB daily rates with the JDK `HttpClient`, a 5 s timeout and no key |
| `JournalEntry`, `JournalLine`, `LedgerAccount`, `JournalSource`, `GeneralLedgerReport`, `JournalEntryRepository` | `domain.model` | General ledger (#259, ADR 0033): the double-entry journal entry (aggregate, R38), its lines, the chart of accounts, the report and the output port |
| `Revaluation`, `AlreadyRevaluedException` | `domain.model` | Revaluation of the foreign-currency position (#261, ADR 0035): the currency, rate and rate date stored with a `REVALUATION` entry (R45), whose source is deterministic from the currency and the rate date (R46) |
| `RevaluationService`, `RevaluationCommands` | `application` | Revalues the position (#261, input port): asks every rate first, outside any unit of work, then books one entry per currency in its own unit of work; administrator only |
| `GeneralLedgerService`, `GeneralLedgerQueries`, `GeneralLedgerCommands`, `GeneralLedgerListener` | `application`, `application.listener` | Books `MoneyDeposited`, `MoneyWithdrawn` and `CurrencyExchanged` from the outbox, once each, answers the administrator's summary and lists, posts and reverses manual entries (#260, ADR 0034; input ports) |
| `JpaJournalEntryRepository`, `JournalEntryEntity` | `adapter.out.persistence` | Output adapter (#259): implements `JournalEntryRepository` on `journal_entry` and `journal_line` (Flyway V5, which also rebuilds the earlier movements) |
| `GeneralLedgerController`, `GeneralLedgerWebController`, `ManualEntryWebController`, `RevaluationWebController`, `FailedEventsWebController` | `adapter.in.rest`, `adapter.in.web` | Input adapters (#259, #260, #261, #298): `GET /api/bank/general-ledger`, `GET`/`POST /api/bank/general-ledger/entries`, `POST …/entries/{id}/reversal`, `POST /api/bank/general-ledger/revaluations` and the «Libro mayor» screen with its «Asientos manuales» section and «Revalorizar ahora», administrator only |
| `JpaCurrencyQuoteRepository`, `CurrencyQuoteEntity` | `adapter.out.persistence` | Output adapter (#257): implements `CurrencyQuoteRepository` on `currency_quote` (Flyway V4) with optimistic locking; a concurrent redemption becomes `QuoteAlreadyRedeemedException` |
| `ForeignCurrencyDepositService` | `application` | Implements the input port `ForeignCurrencyDepositCommands` (#257): quote outside any unit of work, converted deposit in one (quote + account) |
| `TelegramSecurityAlerts`, `TelegramDeliveryAlerts`, `TelegramBot`, `TelegramProperties` | `adapter.out.telegram` | Output adapters (package-private, #232, ADR 0031; #298): implement the `SecurityAlerts` and `DeliveryAlerts` ports of `application` with the Telegram Bot API (JDK `HttpClient`, asynchronous, 5 s timeout); sends nothing without `APP_ALERTS_TELEGRAM_*` |
| `SecurityEvents`, `SecurityEvent`, `OriginPseudonym`, `SecurityAlertsProperties`, `SecurityEventsSupport`, `ForbiddenOperationEvents`, `SignUpLimitCheck` | `adapter.in` | Support shared by the input adapters (#232, ADR 0031): the only writer of the `security` logger (one line per event, no personal data, origin as a pseudonym); counts each type and alerts once through `SecurityAlerts` when a window reaches the threshold |
| `AccountOpeningService`, `MoneyMovementService`, `AccountSegmentReviewService`, `CheckingAccountQueryService` | `application` | Application services, one per input port (#174): opening, money movements, periodic segment review and queries. They use the output ports only, apply account ownership, open accounts through `CheckingAccountFactory`, run every use case inside a `UnitOfWork` and publish the domain events of the saved accounts inside it, to the outbox, which delivers them afterwards (#78, ADR 0021). `AccountSegmentReviewService` is named so because the domain already has `SegmentReviewService`. No Spring annotations: built in `config`, and nobody else sees them |
| `AccountOpeningCommands`, `MoneyMovementCommands`, `SegmentReviewCommands`, `CheckingAccountQueries` | `application` | Input ports, one per group of use cases (#174): open accounts (admin opening, sign-up, another account, regenerate an IBAN), move money (deposit, withdraw, transfer), review segments (scheduled) and query (list, detail, is a username taken). Each input adapter depends only on the ports it uses |
| `AccountUnitOfWork` + `AccountChanges`, `AccountAccess`, `AccountOpener`, `CustomerDirectory`, `UsernameAvailability`, `DueSegmentReview`, `AccountViews` | `application` | Package-private collaborators shared by the services (#174): unit of work that publishes the events of the saved accounts, loading accounts by owner (ADR 0008), the steps of opening an account, customers and their username (R30), the due segment review, and the mapping to views |
| `AccountOwnershipRepository` | `application` | Output port: account ownership. In `application`, not `domain.model`, because the user's identity never reaches the domain (ADR 0008) |
| `CustomerOwnershipRepository` | `application` | Output port (#103): customer ↔ username, in `application` for the same reason (ADR 0012) |
| `UnitOfWork` | `application` | Output port: runs a use case as one unit (load, change, save); in `application` because the boundary of a use case is an application concern (#78) |
| `*Command`, `*Summary`, `AccountDetails`, `Caller`, `CommandValidation` | `application` | Commands, views and `Caller` (records, ADR 0028) and their validation |
| `AuditLogListener`, `CustomerNotificationListener` | `application.listener` | Domain event consumers: audit log and simulated customer notification. Declared in `config`; they keep `@EventListener`, the only Spring dependency allowed in the core (events reach them through Spring) |
| `NotFoundException`, `AccountNotFoundException`, `TargetAccountNotFoundException`, `ForbiddenOperationException`, `OperationNotAllowedException`, `NotACustomerException` | `application` | Application errors |
| `DomainModelRunner` | `adapter.in.cli` | Input adapter (CLI): with the `demo` profile, opens the demo accounts and runs a deposit, two withdrawals (approved and rejected) and a transfer through `AccountOpeningCommands` and `MoneyMovementCommands`, with a `[demo]` trace per use case |
| `CheckingAccount` | `domain.model` | Aggregate root; records its domain events (`pullDomainEvents`); `open` is package-private, used only by the factory |
| `TransactionHistory`, `AccountSegment` | `domain.model` | Package-private parts of the aggregate (#182): its transactions with the check of a stored account, and what the holder's segment means for the account (overdraft, promotion, segment review) |
| `CheckingAccountFactory` | `domain.model` | Factory: number + segment from the verified income (R20), also for a registered customer (#103); built in `config` |
| `Customer` | `domain.model` | Aggregate (#103): a monA Bank customer, identified by their document, with name and e-mail |
| `SegmentReviewService` | `domain.service` | Domain service (#98): when the segment review of an account is due, verifies the income again through the `IncomeVerifier` port and tells the aggregate the result; built in `config` |
| `CustomerSegmentChanged` | `domain.model` | Domain event recorded by the aggregate on every promotion and demotion |
| `SegmentReviewScheduler` | `adapter.in.scheduler` | Input adapter (scheduled task, #98): every day calls `SegmentReviewCommands.reviewSegments()`; here the clock is who calls the hexagon. Scheduling is enabled in `config.SchedulingConfiguration` |
| `GeneralLedgerRevaluationScheduler` | `adapter.in.scheduler` | Input adapter (scheduled task, #261): every day at 17:00 Madrid time (`app.general-ledger.revaluation-cron`, `-zone`) calls `RevaluationCommands.revalue(Caller.system())`; a provider failure is a warning, retried the next day |
| `Clock` (bean in `config`) | `config` | The time the application gives to the domain (`SegmentReviewService.review(account, now)`); a JDK type, so no port is needed |
| `AccountNumberSequence`, `IncomeVerifier` | `domain.model` | Output ports: account numbering and income verification |
| `DomainEvent`, `CheckingAccountOpened`, `MoneyDeposited`, `MoneyWithdrawn`, `WithdrawalRejected` | `domain.model` | Domain events (`record`) |
| `DomainEventPublisher` | `domain.model` | Output port: publishes domain events |
| `CheckingAccountRepository` | `domain.model` | Output port: repository of the aggregate |
| `CustomerRepository` | `domain.model` | Output port (#103): repository of customers |
| `AccountHolder`, `Transaction` | `domain.model` | Entities |
| `AccountNumber`, `MonetaryAmount`, `TaxId`, `EmailAddress` | `domain.model` | Value objects; `TaxId` is a DNI or NIE with its control letter checked (R28) |
| `CustomerSegment`, `TransactionStatus`, `TransactionType` | `domain.model` | Domain enumerations; the segment is decided by the factory |
| `DomainException` and its subclasses (`CurrencyMismatchException`, `DuplicateAccountNumberException`, `DuplicateCustomerException`, `InsufficientInitialDepositException`, `SameAccountTransferException`) | `domain.model` | Business rule violations (422) |
| `MoneyTransferService` | `domain.service` | Domain service (transfers, R17-R19); built in `config` |
| `DomainConfiguration` | `config` | `@Configuration` that builds the core (`MoneyTransferService`, `CheckingAccountFactory`, the four application services, the listeners) and hands it the output adapters by their ports |
| `DddLabApplication` | root | Spring Boot entry point |

## Issues of the phase

| Issue | Title | PR |
| ----- | ----- | -- |
| #14 | Reorganise the packages for the hexagonal architecture | #61 |
| #15 | Output port `CheckingAccountRepository` and in-memory adapter | #62 |
| #16 | Input ports `CheckingAccountCommands` and `CheckingAccountQueries` (split by use case in #174) | #63 |
| #17 | Domain events: publishing and consumers | #64 |
| #18 | Account factory with numbering and income verification ports (back + web, *team*) | #65 |
| #19 | Command-line input adapter | #66 |
| #20 | Wire ports and adapters in `config` without Spring in the core | #67 |
| #21 | Adapter tests without the hexagon | #68 |
| #22 | ArchUnit rules for the hexagonal architecture | #69 |
| #23 | Close phase 2: layers vs hexagonal comparison and `v2-hexagonal` tag | #73 |

After the phase (no milestone), among others: #98 segment by verified income and by balance (PR #100) and #103 customer sign-up, twin of #95 on `Monolithic` (back + web, *team*, ADR 0012).

Issues marked *team* were implemented with `/implement-plan-team` (contract first, ADR 0007).
