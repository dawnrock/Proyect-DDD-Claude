# Plan: Internationalization base (es, en; ca and eu later)

- **Issue:** [#223](https://github.com/dawnrock/Proyect-DDD-Claude/issues/223)
- **Type:** feature
- **Phase:** 2 · Hexagonal architecture
- **Base branch:** `Hexagonal`
- **Date:** 2026-12-01
- **Status:** done
- **Total estimate:** ~100 min (11 tasks)

## Goal

Every user-facing text is hard-coded in Spanish in Java and in the Thymeleaf templates. This issue lays the i18n foundation the next issues build on: message bundles, how the locale of a request is chosen (cookie and `?lang=` on the web, `Accept-Language` on the API, Spanish as the fallback), a language selector in the header, `<html lang>` from the locale, Bean Validation messages resolved from the bundles, and a guard test that keeps the bundles in sync. Only Spanish and English are served here; Catalan and Basque come with #226.

It is the first of four issues: #223 base (this one), #224 errors, #225 web templates and messages, #226 Catalan, Basque and per-locale formats.

### Out of scope

- Moving the existing texts to the bundles (#224 errors, validations and API; #225 templates and web messages). Only the header's «Cerrar sesión» moves here, as the first use of the bundles.
- Catalan and Basque bundles, and number and date formats per locale (#226).
- **Internal messages stay as they are, in Spanish** (user's decision, 2026-12-01): `Objects.requireNonNull(…, "…")`, `IllegalStateException` when rebuilding aggregates, configuration and start-up errors, logs.
- `Monolithic` (frozen).

## Context

Decisions already taken (user, 2026-12-01):

- **Locales:** `es` (default and fallback), `en`; `ca` and `eu` in #226.
- **The domain does not translate.** It cannot depend on Spring (`DomainIsolationTests`), so from #224 business exceptions carry a code and arguments and the inbound adapter translates them (an extension of D4).
- **No new dependencies:** Spring's `MessageSource` (auto-configured by Spring Boot from `spring.messages.*`), `LocaleResolver` / `LocaleChangeInterceptor` from Spring MVC and Thymeleaf's `#{…}`.

Technical decisions of this plan:

- **One `LocaleResolver` for the whole `DispatcherServlet`**, because REST and web share it. Order: a supported `lang` cookie → the best supported match of `Accept-Language` (`Locale.lookup`) → `es`. A browser that has chosen a language on the web keeps it when it calls the API with the same cookie. API clients send no cookie, so for them `Accept-Language` decides. An unsupported or malformed value (`?lang=xx`, `Accept-Language: ***`) falls back silently, never a 400 or 500 (Schemathesis will fuzz the header).
- **It lives in the root of `adapter.in`**, the support package shared by the inbound adapters (`HexagonalArchitectureTests` already leaves it out of the rings). It is not in `config`, because it is about how requests come in, not about wiring the hexagon. As a `WebMvcConfigurer` it is also picked up by every `@WebMvcTest`.
- **The selector** is a set of plain links `href="?lang=en"`, small, in the top-right corner:
  - **Navigation:** a relative URL with only a query keeps the current path. It works without JavaScript, and with `hx-boost` htmx swaps the page in place, so the change feels instant without a full reload. It needs no inline script (CSP, ADR 0025).
  - **Reusable fragment:** `fragments/language :: selector`. The header includes it, and so does the login «doors» screen. That screen has no header (`login.html:17` only includes it with the form), yet it is the first screen a non-Spanish speaker sees.
  - **Responsive (user's decision, 2026-12-01):** on mobile it shows the codes (`ES · EN`); from the `md` breakpoint up (tablet and desktop), the full names (`Español · English`). Screen readers always hear the full name in its own language.
- **Bundles in `src/main/resources/i18n/`**, UTF-8 (`spring.messages.encoding`), `fallback-to-system-locale=false` so a server running with an English default locale still falls back to `messages.properties` (Spanish). Keys: `area.concept.detail` in lower kebab case (`layout.logout`, `language.en`). The name of each language is written in that language (`language.en=English` in every bundle).
- **Bean Validation:** `message = "{key}"` must resolve from the bundles in the request's locale. Spring Boot's `ValidationAutoConfiguration` already builds the validator with a `MessageSource`-aware interpolator, so T5 first proves it with a test and only adds configuration if the test fails.

| Layer / package | File | Change |
| --------------- | ---- | ------ |
| docs | `docs/contracts/internationalization.md` | new: the contract (T0) |
| docs | `docs/adr/0029-internationalization.md`, `docs/adr/README.md`, `CLAUDE.md` | new ADR; the convention «domain error messages in Spanish» becomes «Spanish is the default bundle» |
| resources | `src/main/resources/i18n/messages.properties`, `messages_en.properties`, `application.properties` | bundles and `spring.messages.*` |
| `adapter.in` | `SupportedLocales.java`, `LocaleConfiguration.java` (new) | supported locales, `LocaleResolver`, `LocaleChangeInterceptor` |
| templates | all 16 templates with `<html lang="es">` | `th:lang` |
| templates | `fragments/language.html` (new), `fragments/layout.html`, `login.html` | language selector in the header and on the doors screen, `#{layout.logout}` |
| tests | `MessageBundlesTests`, `LocaleResolutionTests`, `ValidationMessagesTests`, `LanguageSelectorTests`, `TemplatesLangTests`, `DddLabApplicationTests` | new / extended |
| docs | `docs/api/openapi.yaml`, `docs/api/CHANGELOG.md` | `Accept-Language` parameter, 2.4.0 |

## Tasks

### [x] T0 — Contract (~10 min)

- **Side:** both
- **Layer:** docs · resources
- **Files:** `docs/contracts/internationalization.md`, `src/main/resources/i18n/messages.properties`, `src/main/resources/i18n/messages_en.properties`, `src/main/resources/application.properties`
- **Depends on:** —
- **What to do:**
  1. Write the contract from `contract-template.md`, adapted: there is no application service. It covers the supported locales, the resolution order, the `lang` parameter and cookie (name, one-year max age, `HttpOnly`, `SameSite=Lax`), the key convention, the common keys (`layout.logout`, `layout.language`, `language.es`, `language.en`), the selector's markup and ids, and the OpenAPI fragment (`components.parameters.AcceptLanguage`).
  2. Create both bundles with those keys and add `spring.messages.basename=i18n/messages`, `spring.messages.encoding=UTF-8` and `spring.messages.fallback-to-system-locale=false`.
  3. backend-dev and web-dev review and agree on it. Freeze it in a commit.
- **Acceptance criteria:**
  - [x] Contract agreed and frozen in a commit; `./mvnw verify` green with the bundles in place.

### [x] T1 — ADR 0029 and the language convention (~10 min)

- **Side:** back
- **Layer:** docs
- **Files:** `docs/adr/0029-internationalization.md`, `docs/adr/README.md`, `CLAUDE.md`
- **Depends on:** T0
- **What to do:**
  1. ADR 0029 «Internationalization»:
     - What is translated: user-facing errors, validations, `ProblemDetail`s, web messages, templates and enum labels.
     - What is not: the internal messages, which stay in Spanish.
     - The domain carries codes, not texts (#224).
     - The resolution order and the fallback.
     - Bundle location, encoding and key convention.
     - The guard tests.
     - The rejected alternatives: a `MessageSource` in the domain; one resolver per channel.
  2. Add the ADR to the index.
  3. **`CLAUDE.md` (needs the user's explicit approval):** «los mensajes de error del dominio … siguen en español» becomes «los textos para el usuario se escriben primero en español (`messages.properties`, idioma por defecto) y se traducen en los demás ficheros; los mensajes internos siguen en español (ADR 0029)».
- **Acceptance criteria:**
  - [x] ADR in the index; the `CLAUDE.md` change shown to the user and approved before the commit.

### [x] T2 — Bundles guard test (~10 min)

- **Side:** back
- **Layer:** tests
- **Files:** `src/test/java/com/dawnrock/ddd/config/MessageBundlesTests.java`
- **Depends on:** T0
- **What to do:**
  1. Load every `i18n/messages*.properties` in UTF-8. The test checks four things:
     - Every bundle has exactly the keys of `messages.properties`; it names the missing and extra keys.
     - No value is blank.
     - Every bundle's file name matches a locale in `SupportedLocales` (a constant list in the test until T3 creates it).
     - A non-ASCII character survives (`language.es=Español`).
  2. Break it on purpose (remove a key from `messages_en`), see it fail with the key's name, and revert.
- **Acceptance criteria:**
  - [x] `./mvnw test -Dtest=MessageBundlesTests` green, and red naming the key when one is missing.

### [x] T3 — Locale resolution (~10 min)

- **Side:** back
- **Layer:** adapter.in
- **Files:** `src/main/java/com/dawnrock/ddd/adapter/in/SupportedLocales.java`, `src/main/java/com/dawnrock/ddd/adapter/in/LocaleConfiguration.java`, `src/test/java/com/dawnrock/ddd/adapter/in/LocaleResolutionTests.java`
- **Depends on:** T0
- **What to do:**
  1. `SupportedLocales`: the list (`es`, `en`), the default (`es`) and `bestMatch(String acceptLanguage)` with `Locale.LanguageRange.parse` + `Locale.lookup`. A malformed header returns the default.
  2. `LocaleConfiguration` (`@Configuration`, `WebMvcConfigurer`):
     - A bean `localeResolver`, a `CookieLocaleResolver("lang")` with the cookie attributes from the contract.
     - `defaultLocaleFunction` = `bestMatch` of `Accept-Language`.
     - `setLocale` ignores unsupported locales.
     - A `LocaleChangeInterceptor` with `paramName("lang")` and `ignoreInvalidLocale(true)`.
  3. TDD with `MockHttpServletRequest` and `MockHttpServletResponse`, one test each for:
     - No cookie or header → `es`.
     - `Accept-Language: en-GB,en;q=0.9` → `en`.
     - `fr` or `***` → `es`.
     - A `lang=en` cookie → `en`.
     - An unsupported cookie value → falls back to `Accept-Language`.
     - Setting `xx` keeps the previous locale.
- **Acceptance criteria:**
  - [x] `LocaleResolutionTests` green; `HexagonalArchitectureTests` still green.

### [x] T4 — Locale on real requests, REST and web (~10 min)

- **Side:** back
- **Layer:** adapter.in (tests)
- **Files:** `src/test/java/com/dawnrock/ddd/adapter/in/LocaleRequestTests.java`
- **Depends on:** T3
- **What to do:**
  1. `@WebMvcTest` with a test-only `@RestController` (in the test class) that returns `LocaleContextHolder.getLocale()`, plus the security slice the other `@WebMvcTest`s use.
  2. Check four cases:
     - `Accept-Language: en` → `en`.
     - None → `es`.
     - `?lang=en` → `en`, and it sets the cookie with its attributes.
     - The cookie alone → `en`.
- **Acceptance criteria:**
  - [x] The four cases green; a malformed `Accept-Language` answers 200 with `es`, not 400 or 500.

### [x] T5 — Bean Validation messages from the bundles (~10 min)

- **Side:** back
- **Layer:** adapter.in (tests; config only if needed)
- **Files:** `src/test/java/com/dawnrock/ddd/adapter/in/ValidationMessagesTests.java`, the bundles (one test key, e.g. `validation.required`), and `LocaleConfiguration` only if the test fails
- **Depends on:** T0
- **What to do:**
  1. Test with the application's `Validator` (Spring Boot's), a test-only record with `@NotBlank(message = "{validation.required}")` and `LocaleContextHolder` set to `es` and to `en`. It expects the Spanish and the English text.
  2. If it fails, define `LocalValidatorFactoryBean` with `setValidationMessageSource(messageSource)` and record why in the ADR.
- **Acceptance criteria:**
  - [x] The same constraint gives the message of each locale; no `ValidationMessages.properties` in the repository.

### [x] T6 — `<html lang>` from the locale (~5 min)

- **Side:** web
- **Layer:** adapter.in.web (templates)
- **Files:** the 16 templates with `<html lang="es">`, `src/test/java/com/dawnrock/ddd/adapter/in/web/TemplatesLangTests.java`
- **Depends on:** T0
- **What to do:**
  1. `lang="es"` → `th:lang="${#locale.language}"` in every template. The static `lang="es"` stays as the prototype value, so the file still opens in a browser.
  2. A test that reads every template under `templates/` and fails if an `<html>` has no `th:lang`, in the style of `TemplatesCspTests`.
  3. A MockMvc check on `/login` with `Accept-Language: en` → `<html lang="en"`. It works with Spring's default resolver, so it does not wait for T3.
- **Acceptance criteria:**
  - [x] `TemplatesLangTests` green; `/login` in English renders `lang="en"` and in Spanish `lang="es"`.

### [x] T7 — Language selector: header and doors screen (~10 min)

- **Side:** web
- **Layer:** adapter.in.web (templates)
- **Files:** `src/main/resources/templates/fragments/language.html` (new), `src/main/resources/templates/fragments/layout.html`, `src/main/resources/templates/login.html`, `src/main/resources/static/css/app.css`, `src/test/java/com/dawnrock/ddd/adapter/in/web/LanguageSelectorTests.java`
- **Depends on:** T0
- **What to do:**
  1. Fragment `fragments/language :: selector`: a small `<nav class="language-selector" aria-label="#{layout.language}">` with one link per supported language, separated by `·`. Each link has:
     - `href="?lang=xx"`, `hreflang="xx"`, `lang="xx"` and `aria-label="#{language.xx}"`, so screen readers always read the full name in its own language.
     - Inside, two `aria-hidden` spans: the code `XX`, visible only on mobile (`d-md-none`), and the full name `#{language.xx}`, visible from `md` up (`d-none d-md-inline`).
     - The current language's link has `aria-current="true"` and is highlighted.
     - Small text with the brand's tokens (ADR 0023); its own class in `app.css`.
  2. Include it in the header, outside the `th:if` of the logout form, so it shows signed in or not.
  3. Include it on `login.html` in the top-right corner when there is no header (the doors screen).
  4. «Cerrar sesión» → `#{layout.logout}`.
  5. MockMvc tests:
     - **Doors screen and signed-in page:** the selector is there, with two links that each have a code and a name.
     - **`Accept-Language: en`:** the current one is English and the logout button says «Sign out».
     - **Doors screen:** it has exactly one selector, not two, also when the form shows the header.
     - It passes `TemplatesCspTests` and the accessibility tests.
- **Acceptance criteria:**
  - [x] The selector shows on the doors screen, login form, sign-up and account pages: codes below `md`, full names from `md` up, checked at 375 px and 1024 px in T9.
  - [x] It works without JavaScript (a plain link) and with `hx-boost` (no full reload, same page).

### [x] T8 — OpenAPI: `Accept-Language` (~10 min)

- **Side:** back
- **Layer:** docs
- **Files:** `docs/api/openapi.yaml`, `docs/api/CHANGELOG.md`
- **Depends on:** T4
- **What to do:**
  1. `components.parameters.AcceptLanguage` contains:
     - `in: header`, optional, a string.
     - `examples` `es` and `en`.
     - A description: supported languages, the fallback to `es`, and that from #224 the error texts follow it.
  2. A reference from every operation.
  3. `info.version` 2.3.1 → **2.4.0** (a compatible addition, ADR 0014), a CHANGELOG entry and `npx @redocly/cli lint docs/api/openapi.yaml`.
- **Acceptance criteria:**
  - [x] Lint with no errors; `node scripts/contract-test.mjs` passes, with Schemathesis fuzzing the header without 500s.

### [x] T9 — Integration and project status (~10 min)

- **Side:** both
- **Layer:** tests · docs
- **Files:** `src/test/java/com/dawnrock/ddd/DddLabApplicationTests.java`, `docs/ia/estado-del-proyecto.md`, `docs/ia/decisiones.md`, `docs/ia/pendientes.md`, `docs/ia/historial.md`
- **Depends on:** T1-T8
- **What to do:**
  1. A full-context test with three steps:
     - `GET /login?lang=en` → `lang="en"`, «Sign out» absent (not signed in), the `lang` cookie set.
     - The next request with only the cookie → English.
     - `GET /login` with no cookie → Spanish.
  2. `./mvnw spring-boot:run`, then switch the language on the doors screen and on an account page in the browser:
     - With and without JavaScript.
     - At 375 px (codes) and 1024 px (names).
  3. Project status:
     - Status and next step (#224).
     - The decision on resolution order and bundles in `decisiones.md`.
     - In `pendientes.md`: the native-speaker review for #226, and the selector on a page rendered by a POST (a validation error) reloading with GET.
     - A row in `historial.md`.
- **Acceptance criteria:**
  - [x] `./mvnw verify` green; the manual check done and noted in the PR.

### [x] T10 — Fixes from the manual check and the review (~10 min)

- **Side:** both
- **Layer:** adapter.in.web (templates, JS) · docs
- **Files:** `src/main/resources/static/js/app.js`, `src/main/resources/templates/fragments/layout.html`, `docs/contracts/internationalization.md`, `docs/adr/0029-internationalization.md`
- **Depends on:** T9
- **What to do:**
  1. **`<html lang>` after an htmx navigation.** The Playwright check of T9 showed that with `hx-boost` the `<html lang>` kept the previous language: htmx only swaps the `<body>`. `app.js` now copies the `lang` of the incoming page (`htmx:beforeSwap`).
  2. **Header on a narrow phone.** At 375 px, with a long username and Spanish, the header wraps. The selector and the logout form share a container with `ms-auto`, so the wrapped block stays on the right.
  3. **`revisor-ddd` review:** nothing blocking. The contract and the ADR now document four things:
     - the `public` members;
     - the `app.js` step;
     - the selector's list repeating `SupportedLocales`;
     - the cookie without `Secure`.
- **Acceptance criteria:**
  - [x] With and without JavaScript, at 375 px and 1024 px, switching the language changes the texts and `<html lang>`, and there is no horizontal scroll.

## Global acceptance criteria

**Specific:**

- [x] `GET /login?lang=en` sets the `lang` cookie and the following pages are served in English (`<html lang="en">`, header texts).
- [x] The language selector is on every screen, the doors screen included: codes on mobile, full names on tablet and desktop.
- [x] A REST request with `Accept-Language: en` resolves `en`; with `fr`, a malformed value or no header, `es`.
- [x] `MessageBundlesTests` fails when a bundle is missing a key.
- [x] ADR 0029 written and `CLAUDE.md` updated with the user's approval.
- [x] The internal messages (`requireNonNull`, configuration, logs) are untouched.

**Fixed:**

- [x] All tasks and their criteria are checked.
- [x] `./mvnw verify` ends in `BUILD SUCCESS` (JUnit + ArchUnit).
- [x] `./mvnw spring-boot:run` starts and `GET /actuator/health` returns `{"status":"UP"}`.
- [x] The phase architecture is respected (hexagonal: dependencies point to the hexagon), verified by ArchUnit.
- [x] The domain only depends on the JDK (rule D1, which also rejects Lombok; ADR 0009 and 0026), verified by ArchUnit.
- [x] New tests follow `src/test/CLAUDE.md` (method name in English camelCase + `@DisplayName` in Spanish).
- [x] No dependencies added beyond the planned ones (or justified in an ADR).
- [x] If the API changes: `docs/api/openapi.yaml` reflects it with `info.version` bumped per ADR 0014 and an entry in `docs/api/CHANGELOG.md`, `npx @redocly/cli lint docs/api/openapi.yaml` has no errors and `node scripts/contract-test.mjs` passes.
- [x] Any new business term is in `docs/dominio/glosario.md` (n/a: i18n adds no business terms).
- [x] Documentation written or changed by this plan is in English.
- [x] Project status updated: issue status and next step in `docs/ia/estado-del-proyecto.md` (kept short), new decisions in `decisiones.md`, pending items in `pendientes.md` and a row in `historial.md`.

## Risks and open questions

- **`CLAUDE.md` needs the user's explicit approval** (working agreement); T1 stops there until it is given.
- **The cookie also applies to the API:** a browser that chose English on the web gets English API errors (from #224) even with `Accept-Language: es`. This is accepted: API clients do not send the web's cookie. If it bothers, the REST adapter can ignore the cookie later.
- **Selector on a page rendered by a POST** (a form with validation errors): `?lang=xx` reloads the path with GET, so the typed data is lost, or a 405 if the path has no GET. Noted in `pendientes.md`; it can become a `POST /locale` with a redirect if it matters.
- **Team for a small web side:** the issue has `lado:back` and `lado:web`, so it goes through `implement-plan-team`. The web side is only T6-T7. If the user prefers, `/implement-plan 223` can do it alone in order.
