# 0029 · Internationalization

- **Status:** accepted · 2026-12-01
- **Issue:** #223 (followed by #224, #225 and #226) · **Related:** D4 (inbound adapters translate domain exceptions), [ADR 0005](0005-thymeleaf.md) (Thymeleaf), [ADR 0014](0014-contract-versioning.md) (the API contract), [ADR 0025](0025-security-headers.md) (CSP)

## Context

Every user-facing text was hard-coded in Spanish: domain and application exception messages, Bean Validation messages, `ProblemDetail` titles of the API, flash messages of the web controllers, and about 140 texts in the Thymeleaf templates, which had `lang="es"` fixed. The application must be offered at least in Spanish and English. The user also wants Catalan and Basque.

The domain must stay free of Spring (`DomainIsolationTests`), so it cannot use a `MessageSource`.

## Decision

- **Languages:**
  - `es` is the default and fallback language.
  - `en` is served from #223.
  - `ca` (Catalan) and `eu` (Basque) are served from #226. Claude wrote their first version, and a native speaker still has to review it.
  - The supported list lives in `adapter.in.SupportedLocales`.
- **What is translated:** every text the user sees:
  - errors of the domain, of `application` and of the adapters;
  - Bean Validation messages and `ProblemDetail`s;
  - flash messages, templates and enum labels.
- **What is not translated** (user's decision, 2026-12-01). These messages stay in Spanish and as they are, because the user never sees them:
  - `Objects.requireNonNull(…, "…")`;
  - the `IllegalStateException`s thrown when rebuilding aggregates;
  - configuration and start-up errors;
  - logs.
- **The domain does not translate** (from #224):
  - A business exception carries a **code and its arguments**.
  - The inbound adapter turns them into text with the `MessageSource` and the request's locale, as an extension of D4.
  - `getMessage()` keeps a Spanish text for the logs.
  - **`domain.model.Translatable`** is a JDK-only interface: `messageCode()` and `messageArguments()`. `DomainException` implements it.
  - **`domain.model.InvalidValueException`** is a value the domain rejects and that the user can cause: a mistyped document, an invalid IBAN, a non-positive amount. It extends `IllegalArgumentException` (a 400 in the API, not a broken business rule) and implements `Translatable`.
  - **D4 amended (#224, approved by the user on 2026-12-01).** The inbound adapters may know the domain's error types: `DomainException` and its subclasses, `InvalidValueException`, and `Translatable`. They still may not know aggregates, entities, value objects or services. ArchUnit `inputAdaptersOnlyKnowTheDomainErrors` allows exactly the domain types assignable to `Translatable`.
    - This keeps the hexagonal rule, since dependencies still point inwards, and the intent of D4: the adapters never handle the model.
    - The rejected alternative: making value rejections a `DomainException`. It would have turned those 400s into 422s, an incompatible API change.
- **Message bundles:**
  - **Files:** `src/main/resources/i18n/messages.properties` is Spanish; `messages_<language>.properties` holds each other language.
  - **Encoding:** UTF-8 (`spring.messages.encoding`).
  - **Fallback:** `spring.messages.fallback-to-system-locale=false`, so the fallback is always Spanish, whatever the server's default locale.
  - **Keys:** `area.concept.detail`, lower case, with words joined by hyphens.
  - **Language names** are written in their own language.
  - **Bean Validation** uses `message = "{key}"`. Spring Boot's validator already resolves those keys from the `MessageSource` in the request's locale (`ValidationMessagesTests`), so there is no `ValidationMessages.properties`.
- **How a request's locale is chosen.** One `LocaleResolver` serves the API and the web, because they share the `DispatcherServlet`. It lives in `adapter.in.LocaleConfiguration`. The order is:
  1. `?lang=xx`, which also sets the `lang` cookie.
  2. The `lang` cookie: one year, `HttpOnly`, `SameSite=Lax`.
  3. The best supported match of `Accept-Language`.
  4. `es`.

  An unsupported or malformed value is ignored and never causes a 400 or 500.
- **Web:**
  - Every template has `th:lang="${#locale.language}"` (`TemplatesLangTests`).
  - The language selector is the fragment `fragments/language :: selector`. It goes in the header and on the login doors screen, which has no header.
  - It is made of plain links `?lang=xx`: no JavaScript, it is CSP-safe, and `hx-boost` swaps the page in place.
  - It shows codes on mobile and full names from the `md` breakpoint up.
  - htmx only swaps the `<body>`, so `app.js` copies the incoming page's `lang` onto `<html>` after each navigation.
- **Formats by language (#226, English choice by the user on 2026-12-02):**
  - **Where:** in the web, `WebFormat` formats with a regional locale per language: `es-ES`, `en-GB`, `ca-ES` and `eu-ES`. Any other language is formatted as Spanish.
  - **Amounts:** `1.000,00 €` in Spanish, Catalan and Basque, and `€1,000.00` in English. Grouping is always on, and the minus sign goes first (`−€25.00`).
  - **Dates:** `dd/MM/yyyy HH:mm` in Spanish, Catalan and English, and `yyyy/MM/dd HH:mm` in Basque. Both are fixed patterns, because the JDK's localized styles give `26/3/7` in Basque and a US 12-hour clock in `en`. Dates are shown in the server's zone; #238 moves them to Madrid time.
  - **The API keeps its formats:** JSON numbers and ISO-8601.
- **Apostrophes:** Spring applies `MessageFormat` whenever a call carries arguments. In texts with `{n}`, apostrophes are doubled (`''`); in texts without it, they are single. `MessageBundlesTests` checks both. `ErrorCatalogueTests` renders every error in every language and checks that its apostrophes survive.
- **API:** the optional `Accept-Language` header is documented on every operation (contract 2.4.0).
- **Guard:** `MessageBundlesTests` fails when a bundle lacks a key of `messages.properties`, has an extra one, has a blank value, or is for a language that is not supported.

## Alternatives

- **A `MessageSource` (or a translation port) in the domain:** it would put presentation in the model and break the domain's isolation. Codes and arguments keep the domain free of languages.
- **One resolver per channel** (`Accept-Language` for the API, a cookie for the web): two pieces for the same job. API clients send no cookie anyway, so the shared resolver behaves like `Accept-Language` for them.
- **Changing the language in the browser only**, sending every text to JavaScript: it goes against server-rendered Thymeleaf and the CSP. With `hx-boost`, the server round trip is not noticed.
- **`ValidationMessages.properties` for Bean Validation:** a second set of files to keep in sync. The `MessageSource` already covers it.

## Consequences

- **Adding a language** takes four changes, and `MessageBundlesTests` and `LanguageSelectorTests` fail if one is missing:
  - a new bundle;
  - a new entry in `SupportedLocales`;
  - the language in the selector's list (`fragments/language.html`);
  - an update of the API contract.
- **Every new user-facing text** needs a key in every bundle; the guard test enforces it.
- **The cookie is not `Secure`:** `CookieLocaleResolver` takes a fixed flag, and the cookie holds no secret.
- **The cookie applies to the API too:** a browser that chose English on the web gets English API errors even with `Accept-Language: es`. This is accepted, because API clients do not carry the web's cookie.
- **Tests on texts** must fix the request's locale. Domain tests check error codes instead of texts (from #224).
- **Translations** into Catalan and Basque need a native speaker's review (#226).
