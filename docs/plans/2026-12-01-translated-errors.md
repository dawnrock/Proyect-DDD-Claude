# Plan: Business errors, validations and API errors translated by language

- **Issue:** [#224](https://github.com/dawnrock/Proyect-DDD-Claude/issues/224)
- **Type:** refactor
- **Phase:** 2 · Hexagonal architecture
- **Base branch:** `Hexagonal`
- **Date:** 2026-12-01
- **Status:** in progress
- **Total estimate:** ~150 min (16 tasks)

## Goal

Every error the user sees reaches them in their language, using the base of #223 (ADR 0029):

- business errors of the domain and of `application`;
- Bean Validation messages;
- the API's `ProblemDetail`s;
- the error messages the web shows.

The domain does not translate. An exception the user can see carries a **code and its arguments**, and the inbound adapter turns them into text with the `MessageSource` and the request's locale.

**What must not change:**

- **In Spanish, every text stays exactly as today.** Spanish is the default bundle, and `getMessage()` keeps today's Spanish text for the logs. The existing tests, with no `Accept-Language`, stay green unchanged.
- **The HTTP statuses** (400, 401, 403, 404, 415, 422, 429, 503) stay as they are.
- **The API contract** only gains a property.

### Out of scope

- **Internal messages stay as they are, in Spanish** (user's decision, 2026-12-01):
  - `Objects.requireNonNull(…)`;
  - the `IllegalStateException`s of rebuilding aggregates and of `AccountSegment`;
  - configuration and start-up errors: `Auth0Properties`, `JwtSupport`, `*Properties`, `RealisticModeCheck`, `SecuritySupport`, `MonABankIbans`, the outbox;
  - logs;
  - the `OAuth2Error` descriptions meant for clients' logs (`UnlinkedAccessTokenException`, `Auth0UnavailableException`).
- **Success and outcome messages of the web and its templates** (#225): «Ingreso de … aprobado», «Retirada … rechazada», «Cuenta … abierta», the welcome message, the 403/404 pages and the segment labels.
- **Catalan and Basque** (#226).

## Context

The inventory of 2026-12-01 is in the issue. How errors reach the user today:

- **REST:** `RestExceptionHandler` maps four kinds of error, and the `detail` is `exception.getMessage()` in Spanish:
  - `DomainException` → 422;
  - `NotFoundException` → 404;
  - `OperationNotAllowedException` → 403;
  - `IllegalArgumentException` → 400.

  The titles are Spanish constants. The 401, 403 and 503 of the security chain are written by `ApiSecurityConfig`, outside the `DispatcherServlet`.
- **Web:**
  - The controllers put `e.getMessage()` in the form (`result.reject`), in a flash attribute or in `backToData`.
  - Validation messages are literals in `@NotBlank(message = "…")`.
  - `OpenAccountCommand.TAX_ID_MESSAGE` and `USERNAME_MESSAGE` are shared between the annotations and `validate()`.

**Design decisions:**

- **`domain.model.Translatable`** is a JDK-only interface: `String messageCode()` and `List<Object> messageArguments()`. Every exception that reaches the user implements it:
  - `DomainException`, which gets a constructor `(code, spanishText, arguments…)`;
  - the new `InvalidValueException`;
  - the bases of `application` (`NotFoundException`, `OperationNotAllowedException`);
  - the user-facing exceptions of `adapter.in`.
- **Values the domain rejects stay 400.** They become **`domain.model.InvalidValueException extends IllegalArgumentException implements Translatable`**, not a `DomainException`. A `DomainException` would turn them into 422 and break the contract. The `catch (IllegalArgumentException e)` blocks of the adapters keep working.
- **D4 is amended:** the inbound adapters may know `DomainException` and its subclasses, `InvalidValueException` and `Translatable`, and nothing else of the domain (ArchUnit rule, ADR 0029).
- **`adapter.in.ErrorMessages`** (a bean of `LocaleConfiguration`, root of `adapter.in`, so `@WebMvcTest`s get it) is the only translator:
  - `String of(Throwable e)` uses `LocaleContextHolder`.
  - For a `Translatable`, it calls `messageSource.getMessage(code, arguments, e.getMessage(), locale)`. If a key is missing, the Spanish text still shows.
  - Any other exception keeps its `getMessage()`.
  - REST and web both use it.
- **The codes are the bundle keys.** Domain and application errors live under `error.*` (`error.initial-deposit.insufficient`), and validation errors under `validation.*` (`validation.tax-id.format`).
  - A rule that Bean Validation and `validate()` share uses **one key for both**. The constant becomes the code (`TAX_ID_CODE = "validation.tax-id.format"`), and the annotation uses `message = "{" + OpenAccountCommand.TAX_ID_CODE + "}"`, which is a compile-time constant.
  - A message whose text depended on a Spanish fragment gets **one code per case**:
    - `ForbiddenOperationException("abrir cuentas")`;
    - `requireValidAmount(…, "El importe")` vs `"El depósito inicial"`.
- **The arguments** are the same values today's messages print. `MessageFormat` writes numbers in the request's locale (`999.999.999,99` in Spanish).
- **Guard `ErrorCatalogueTests`:** one sample of every translatable exception. For each sample it checks that the Spanish bundle, formatted with its arguments, gives exactly `getMessage()`, and that the English bundle has the key. This keeps the Spanish text in one meaning in both places.
- **Security chain:** `ApiSecurityConfig` writes its bodies before the `DispatcherServlet`, so it resolves the language with the `LocaleResolver` bean of #223.
- **`ProblemDetail` gains `code`:**
  - the exception's code;
  - for the handler's own errors, a fixed one: `request.invalid-fields`, `request.malformed`, `media-type.unsupported`, `auth.bad-credentials`, `auth.too-many-attempts`, `sign-up.too-many`, `auth.unauthenticated`, `auth.invalid-token`, `auth.forbidden`, `auth.unavailable`.

  The contract goes 2.4.0 → 2.5.0, an addition.

| Layer / package | File | Change |
| --------------- | ---- | ------ |
| `domain.model` | `Translatable` (new), `InvalidValueException` (new), `DomainException` and its 5 subclasses | code and arguments |
| `domain.model` | `TaxId`, `EmailAddress`, `AccountNumber`, `CheckingAccount`, `Customer`, `AccountHolder` | user-facing rejections → `InvalidValueException` |
| `application` | `NotFoundException`, `OperationNotAllowedException` and subclasses, `CommandValidation`, `OpenAccountCommand`, `SignUpCommand`, `TransferCommand`, `AccountOpeningService`, `CustomerDirectory` | codes |
| `adapter.in` | `ErrorMessages` (new), `UsernameTakenException`, `TooManySignUpsException`, `TooManyLoginAttemptsException`, `IdentityAlreadyLinkedException`, `PendingIdentityExpiredException`, `CustomerRegistration` | translator and codes |
| `adapter.in.rest` | `RestExceptionHandler`, `ApiSecurityConfig`, `Auth0AccessTokens`, `*Request` | translated `ProblemDetail` with `code`; `{key}` messages |
| `adapter.in.web` | `*Form`, `SignUpController`, `IdentityLinkController`, the movement and opening controllers | `{key}` messages; translated errors |
| resources | `i18n/messages.properties`, `messages_en.properties` | `error.*`, `validation.*`, `problem.*` keys |
| tests | `HexagonalArchitectureTests`, `ErrorCatalogueTests` (new), tests in English per adapter | D4 amended; guards |
| docs | `docs/adr/0029-internationalization.md`, `docs/api/openapi.yaml`, `docs/api/CHANGELOG.md` | D4 amendment; `code`, 2.5.0 |

## Tasks

### [x] T1 — Characterization of today's error texts (~10 min)

- **Layer:** tests
- **Files:** `src/test/java/com/dawnrock/ddd/adapter/in/rest/RestExceptionHandlerTests.java` (or the existing REST tests), `src/test/java/com/dawnrock/ddd/adapter/in/web/*ControllerTests.java`
- **Depends on:** —
- **What to do:**
  1. Check that every error path has a test pinning its status, title and Spanish text:
     - in REST: each `RestExceptionHandler` branch, the 401, 403 and 503 of `ApiSecurityConfig`, and the 400 with `errors`;
     - on the web: a domain error in a form, a rejected command, and the sign-up and identity-link errors.
  2. Add the missing ones, written with **literal** Spanish texts rather than the constants that will disappear.
  3. These tests must stay green unchanged until the end.
- **Acceptance criteria:**
  - [x] Every branch listed has a Spanish characterization test; each new one was seen red by changing its text and reverting.

### [x] T2 — `Translatable` and `DomainException` with code (~10 min)

- **Layer:** domain
- **Files:** `domain/model/Translatable.java`, `DomainException.java`, the 5 subclasses, the bundles, `src/test/java/com/dawnrock/ddd/adapter/in/ErrorCatalogueTests.java`, the domain tests
- **Depends on:** T1
- **What to do:**
  1. `Translatable` and `DomainException(String code, String spanishText, Object... arguments)`, implementing `messageCode()` and `messageArguments()` (an immutable list). Hand-written, no Lombok.
  2. Give each subclass its code: `error.currency.mismatch`, `error.account-number.duplicate`, `error.customer.duplicate`, `error.initial-deposit.insufficient`, `error.transfer.same-account`.
  3. Add the `es` and `en` keys.
  4. Create `ErrorCatalogueTests` with the five samples.
  5. Add a domain test asserting the code and the arguments of each exception.
- **Acceptance criteria:**
  - [x] `ErrorCatalogueTests` green: for each sample, the Spanish bundle formatted with its arguments equals `getMessage()`, and the English key exists.
  - [x] Domain tests check codes. Their existing message assertions are unchanged and green.

### [x] T3 — `InvalidValueException` for values the domain rejects (~10 min)

- **Layer:** domain
- **Files:** `domain/model/InvalidValueException.java`, `TaxId.java`, `EmailAddress.java`, `AccountNumber.java`, `CheckingAccount.java`, `Customer.java`, `AccountHolder.java`, the bundles, `ErrorCatalogueTests`, the domain tests
- **Depends on:** T2
- **What to do:**
  1. Write `InvalidValueException extends IllegalArgumentException implements Translatable`.
  2. Throw it, instead of `IllegalArgumentException`, only for the rejections a user can cause:
     - the tax id's format and control letter;
     - an invalid e-mail;
     - an invalid IBAN;
     - an IBAN that is not monA Bank's, and an account that already has that number;
     - an operation amount that is not positive;
     - a blank customer or holder name.

     `requireNonNull` and the rebuild checks are not touched.
  3. Add the keys and the samples.
- **Acceptance criteria:**
  - [x] Each rejection throws `InvalidValueException` with its code, and is still an `IllegalArgumentException`.
  - [x] REST still answers 400, with the same Spanish text (T1 green).

### [x] T4 — ArchUnit: D4 amended (~5 min)

- **Layer:** tests · docs
- **Files:** `src/test/java/com/dawnrock/ddd/HexagonalArchitectureTests.java`, `docs/adr/0029-internationalization.md`
- **Depends on:** T3
- **What to do:**
  1. `inputAdaptersOnlyKnowTheDomainExceptions` (renamed `inputAdaptersOnlyKnowTheDomainErrors`) allows `DomainException` and its subclasses, `InvalidValueException` and `Translatable`.
  2. Validate the rule by breaking it: use a value object in `adapter.in.rest`, see it red, and revert.
  3. Record the amendment in ADR 0029.
- **Acceptance criteria:**
  - [x] The rule is green, and red with a value object in an adapter.

### [x] T5 — `application`: not found and not allowed with code (~10 min)

- **Layer:** application
- **Files:** `NotFoundException`, `AccountNotFoundException`, `TargetAccountNotFoundException`, `OperationNotAllowedException`, `ForbiddenOperationException`, `NotACustomerException`, `AccountOpeningService` (call sites of `ForbiddenOperationException`), the bundles, `ErrorCatalogueTests`
- **Depends on:** T2
- **What to do:**
  1. Both bases implement `Translatable`.
  2. `ForbiddenOperationException` takes an operation code instead of a Spanish fragment: `error.forbidden.open-accounts`, `error.forbidden.regenerate-account-number`.
  3. Give the others their codes: `error.account.not-found`, `error.target-account.not-found`, `error.not-a-customer`.
  4. Add the keys and the samples.
- **Acceptance criteria:**
  - [x] Codes checked in the application tests; Spanish texts unchanged (T1 green).

### [x] T6 — `application`: command validation with codes (~10 min)

- **Layer:** application
- **Files:** `CommandValidation`, `OpenAccountCommand`, `SignUpCommand`, `TransferCommand`, `AccountOpeningService`, `CustomerDirectory`, the bundles, `ErrorCatalogueTests`
- **Depends on:** T3
- **What to do:**
  1. The checks throw `InvalidValueException` with their codes.
  2. The `*_MESSAGE` constants become `*_CODE` (`validation.tax-id.format`, `validation.username.format`, `validation.owner-username.format`, `validation.email.format`), keeping their Spanish text in the bundle.
  3. Give the amount rules one code per subject: `validation.amount.positive`, `validation.amount.max`, `validation.initial-deposit.positive`, `validation.initial-deposit.max`. Plus `validation.currency.iso`, `validation.target-account-number.format` and `validation.full-name.required`.
  4. Give the rules of `AccountOpeningService` and `CustomerDirectory` their own codes:
     - the holder's name, e-mail and username required for a new customer;
     - a tax id that already belongs to a customer;
     - a username that already belongs to another customer;
     - a customer without a username.
  5. Add the keys and the samples.
- **Acceptance criteria:**
  - [x] The application tests check codes; T1 green.
  - [x] The adapters still compile with the renamed constants. Their annotations change in T10 and T11; for now they use `"{" + CODE + "}"`.

### [x] T7 — `adapter.in`: user-facing exceptions with code (~10 min)

- **Layer:** adapter.in
- **Files:** `UsernameTakenException`, `TooManySignUpsException`, `TooManyLoginAttemptsException`, `IdentityAlreadyLinkedException`, `PendingIdentityExpiredException`, `CustomerRegistration` (minimum password length), the bundles, `ErrorCatalogueTests`
- **Depends on:** T3
- **What to do:**
  1. They implement `Translatable` (or throw `InvalidValueException`) with codes under `error.*`.
  2. Add the keys and the samples.
- **Acceptance criteria:**
  - [x] Codes checked in their tests; T1 green.

### [x] T8 — `ErrorMessages`, the only translator (~10 min)

- **Layer:** adapter.in
- **Files:** `adapter/in/ErrorMessages.java`, `adapter/in/LocaleConfiguration.java` (its bean, so `@WebMvcTest`s get it), `src/test/java/com/dawnrock/ddd/adapter/in/ErrorMessagesTests.java`
- **Depends on:** T2, T3
- **What to do:**
  1. TDD with a `StaticMessageSource` or the real bundles:
     - a `Translatable` in `es` and in `en`;
     - an unsupported locale falls back to Spanish;
     - a code missing from the bundles gives `getMessage()`;
     - a plain exception gives `getMessage()`;
     - numeric arguments are formatted per locale.
  2. Add `String of(Throwable)` (with `LocaleContextHolder`) and `String text(String code, Object... arguments)`, for the fixed keys of the handlers and controllers.
- **Acceptance criteria:**
  - [x] `ErrorMessagesTests` green; no other class calls `messageSource.getMessage` for errors.

### [x] T9 — REST: translated `ProblemDetail`s with `code` (~10 min)

- **Layer:** adapter.in.rest
- **Files:** `RestExceptionHandler.java`, `ApiProblems.java` (new: builds the translated `ProblemDetail`s; it keeps `RestExceptionHandler` under PMD's coupling limit, and T10 reuses it), the bundles (`problem.*` titles and fixed details), `src/test/java/com/dawnrock/ddd/adapter/in/rest/RestErrorsInEnglishTests.java`. `Auth0AccessTokens.UNLINKED_DETAIL` moves to T10, because the security chain writes it.
- **Depends on:** T5, T6, T7, T8
- **What to do:**
  1. Translate titles and details with `ErrorMessages`, and add `problem.setProperty("code", …)`.
  2. The 400 with `errors` keeps the per-field messages from Bean Validation, which are already in the request's language.
  3. The title constants become keys.
  4. Tests in English and in Spanish:
     - a 422 for an insufficient initial deposit;
     - a 404 for a missing account;
     - a 400 for a field and for a malformed JSON;
     - a 415;
     - a 429 at the token endpoint.
- **Acceptance criteria:**
  - [x] With `Accept-Language: en`, title and detail are in English and `code` is present. Without it, the same Spanish texts as today (T1 green) plus `code`.

### [x] T10 — REST: security chain errors and request validation (~10 min)

- **Layer:** adapter.in.rest
- **Files:** `ApiSecurityConfig.java`, `ApiErrorResponses.java` (new: the chain's entry point and access-denied handler, taken out of `ApiSecurityConfig` for PMD's coupling limit), `Auth0AccessTokens.java` (its `UNLINKED_DETAIL` becomes a key), `ErrorMessages` (overloads with an explicit `Locale`), `SignUpRequest`, `OpenAccountRequest`, `MovementRequest`, `TransferRequest`, `TokenRequest`, the bundles, `ApiErrorsInEnglishTests`
- **Depends on:** T9
- **What to do:**
  1. The 401, 403 and 503 of the chain resolve the language with the `LocaleResolver` bean and translate with `ErrorMessages`, adding `code`.
  2. The `message = "…"` of the requests become `{key}`, with the limits as parameters (`{min}`, `{value}`), not concatenated.
- **Acceptance criteria:**
  - [x] A 401 with `Accept-Language: en` is in English.
  - [x] A request with invalid fields gives `errors` in English.
  - [x] Both are unchanged in Spanish.

### [x] T11 — Web: form validation with keys (~10 min)

- **Layer:** adapter.in.web
- **Files:** `SignUpForm`, `OpenAccountForm`, `AnotherAccountForm`, `MovementForm`, `TransferForm`, `IdentityLinkForm`, the bundles
- **Depends on:** T6
- **What to do:**
  1. The `message = "…"` become `{key}`, sharing keys with the requests where the text is the same.
  2. The «Las contraseñas no coinciden» of `SignUpController` (`rejectValue`) goes through its key.
  3. Tests: a form with errors in English.
- **Acceptance criteria:**
  - [x] The field errors show in the chosen language; the accessibility tests of #145 stay green.

### [x] T12 — Web: errors shown by the controllers (~10 min)

- **Layer:** adapter.in.web
- **Files:** `DepositWebController`, `WithdrawalWebController`, `TransferWebController`, `OpenAccountWebController`, `AnotherAccountWebController`, `SignUpController`, `IdentityLinkController`; `ProgrammaticSignIn` becomes a static utility (it holds no state), which keeps `SignUpController` under PMD's coupling limit once it gets `ErrorMessages`; `RestExceptionHandler` shares the new `error.login.bad-credentials` key
- **Depends on:** T8, T11
- **What to do:**
  1. `result.reject(…, e.getMessage())`, `backToData(…, e.getMessage())`, the flash `signUpError` and the `linkError` messages use `ErrorMessages`.
  2. So do the fixed texts: too many sign-ups with its minutes, too many attempts, wrong credentials, user already linked.
  3. Tests in English, one per controller family.
- **Acceptance criteria:**
  - [x] A domain error on the web is shown in English with `?lang=en`, and as today in Spanish.

### [x] T13 — Guard: no `getMessage()` shown to the user (~5 min)

- **Layer:** tests
- **Files:** `src/test/java/com/dawnrock/ddd/HexagonalArchitectureTests.java` (rule `webAndApiNeverShowAnExceptionMessage`; the ArchUnit rules live there, per `src/test/CLAUDE.md`)
- **Depends on:** T9, T10, T12
- **What to do:**
  1. A rule: no class in `adapter.in.web` or `adapter.in.rest` calls `Throwable.getMessage()`, except where justified by a comment (ArchUnit `callMethod`).
  2. Validate it by breaking it.
- **Acceptance criteria:**
  - [x] Green; red with a `getMessage()` in a controller.

### [x] T14 — OpenAPI: `code` in errors (~10 min)

- **Layer:** docs
- **Files:** `docs/api/openapi.yaml`, `docs/api/CHANGELOG.md`
- **Depends on:** T10
- **What to do:**
  1. `ProblemDetail` gets the optional property `code`: a string, stable, meant for clients.
  2. The description lists the fixed codes and the rule that business codes are `error.*` and `validation.*`.
  3. The examples carry it.
  4. `AcceptLanguage` now says the error texts follow it.
  5. Bump 2.4.0 → **2.5.0**, add the CHANGELOG entry, then check: Redocly lint, `check-contract-version.mjs` with oasdiff, and `node scripts/contract-test.mjs`.
- **Acceptance criteria:**
  - [x] Lint without errors; oasdiff gives no breaking change; Schemathesis green.

### [ ] T15 — Integration and project status (~10 min)

- **Layer:** tests · docs
- **Files:** `src/test/java/com/dawnrock/ddd/DddLabApplicationTests.java`, `docs/ia/estado-del-proyecto.md`, `decisiones.md`, `pendientes.md`, `historial.md`
- **Depends on:** T1-T14
- **What to do:**
  1. A full-context test: an insufficient initial deposit through the API with `Accept-Language: en` gets 422 in English with `code`, and without the header, Spanish.
  2. Manual check with `spring-boot:run` (Playwright): a deposit error and a sign-up error on the web in English and in Spanish.
  3. Project status and the pending items: the leftovers for #225, and apostrophes in `MessageFormat` for the Catalan of #226.
- **Acceptance criteria:**
  - [ ] `./mvnw verify` green; the manual check noted in the PR.

### [x] T16 — Fixes from the review (~10 min)

- **Layer:** domain · application · tests · docs
- **Files:** `DomainException`, `InvalidValueException`, `NotFoundException`, `OperationNotAllowedException`, `ErrorCatalogueTests`, `DomainExceptionCodesTests`, `docs/arquitectura/fase-2-hexagonal.md`, this plan
- **Depends on:** T15
- **What to do** (from `revisor-ddd`):
  1. A `null` argument no longer makes the error's constructor fail (`List.of` → an unmodifiable `Arrays.asList`).
  2. `ErrorCatalogueTests` throws the real domain rejections of `CheckingAccount`: a number that is not monA Bank's, the same number, and a non-positive amount. Before, it used hand-copied texts.
  3. The phase-2 architecture document states the D4 amendment, and this plan's context line on `ErrorMessages` now matches the code.
- **Acceptance criteria:**
  - [x] `./mvnw verify` green; a `null` argument is accepted (test).

## Global acceptance criteria

**Specific:**

- [ ] No exception that reaches the user builds its shown text in the domain: it carries a code and arguments, and an inbound adapter translates it.
- [ ] An insufficient initial deposit through the API with `Accept-Language: en` gets the `ProblemDetail` in English with `code`; without the header, in Spanish as today.
- [ ] A web form with validation errors shows them in the chosen language.
- [ ] Domain tests check the error code; web and REST tests on English texts fix the request's language; the Spanish tests of T1 are unchanged.
- [ ] `openapi.yaml` documents `code` in errors (2.5.0).
- [ ] The internal messages (`requireNonNull`, rebuilding, configuration, logs) are untouched.
- [ ] HTTP statuses unchanged.

**Fixed:**

- [ ] All tasks and their criteria are checked.
- [ ] `./mvnw verify` ends in `BUILD SUCCESS` (JUnit + ArchUnit).
- [ ] `./mvnw spring-boot:run` starts and `GET /actuator/health` returns `{"status":"UP"}`.
- [ ] The phase architecture is respected (hexagonal: dependencies point to the hexagon), verified by ArchUnit; D4 amended in T4.
- [ ] The domain only depends on the JDK (rule D1, which also rejects Lombok; ADR 0009 and 0026), verified by ArchUnit.
- [ ] New tests follow `src/test/CLAUDE.md` (method name in English camelCase + `@DisplayName` in Spanish).
- [ ] No dependencies added beyond the planned ones (or justified in an ADR).
- [ ] If the API changes: `docs/api/openapi.yaml` reflects it with `info.version` bumped per ADR 0014 and an entry in `docs/api/CHANGELOG.md`, `npx @redocly/cli lint docs/api/openapi.yaml` has no errors and `node scripts/contract-test.mjs` passes.
- [ ] Any new business term is in `docs/dominio/glosario.md` (n/a unless an error names a new concept).
- [ ] Documentation written or changed by this plan is in English.
- [ ] Project status updated: issue status and next step in `docs/ia/estado-del-proyecto.md` (kept short), new decisions in `decisiones.md`, pending items in `pendientes.md` and a row in `historial.md`.

## Risks and open questions

- **D4 amendment:** the adapters may now know `InvalidValueException` and `Translatable` besides `DomainException`. The alternative, making value rejections a `DomainException`, would turn those 400s into 422s, an incompatible API change (major version). This needs the user's OK, as it changes an architecture rule.
- **Two copies of the Spanish text:** it lives in the exception, for `getMessage()` and the logs, and in `messages.properties`. `ErrorCatalogueTests` keeps them equal, but only for the exceptions it has a sample of; a forgotten sample is caught only by `revisor-ddd`.
- **`MessageFormat`:**
  - A text with arguments must double its apostrophes (`''`). It does not matter in Spanish or English, but it does in Catalan (#226: `l''import`).
  - Numbers are formatted per locale. A limit such as `999999999.99` will read `999.999.999,99` in Spanish, whereas today it is a plain string. `ErrorCatalogueTests` will show whether that changes a current text; if it does, the argument is passed as text to keep the Spanish exact.
- **Size:** 15 tasks in one PR. If it grows, it can be split at T8, putting domain and application in one PR and the adapters in another.
