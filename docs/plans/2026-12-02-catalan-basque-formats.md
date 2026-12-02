# Plan: Catalan, Basque and amount and date formats by language

- **Issue:** [#226](https://github.com/dawnrock/Proyect-DDD-Claude/issues/226)
- **Type:** feature
- **Phase:** 2 · Hexagonal architecture
- **Base branch:** `Hexagonal`
- **Date:** 2026-12-02
- **Status:** done
- **Total estimate:** ~75 min (8 tasks, T8 from the review)

## Goal

Serve the application in **Catalan** (`ca`) and **Basque** (`eu`) besides Spanish and English. Every screen should follow `?lang=ca|eu`, and every REST error should follow `Accept-Language: ca|eu`. Amounts and dates in the web should be formatted for the active language instead of the fixed Spanish style that #225 left behind.

Agreed with the user (2026-12-02): English uses the **British** conventions. Amounts read `€1,234.50`: decimal point, comma grouping and the symbol before the number. Dates read `07/03/2026 09:05`: day first, 24-hour clock. Spanish and Catalan keep `1.234,50 €` and `07/03/2026 09:05`. Basque keeps `1.234,50 €` and writes the year first, `2026/03/07 09:05`.

### Out of scope

- Time zones. Dates keep being shown in the server's zone, exactly as `#temporals.format` does today.
- REST payloads. Amounts stay JSON numbers and dates stay ISO-8601: only the `ProblemDetail` texts are translated.
- Internal messages (`requireNonNull`, rebuilding aggregates, configuration, logs). They stay in Spanish (CLAUDE.md, ADR 0029).
- The final review of the Catalan and Basque wording by a native speaker. It is flagged in the PR and in `pendientes.md`.

## Context

The base (#223), the error codes (#224) and the web texts (#225) are merged. Every user-facing text is a key in `i18n/messages.properties`, with its English translation in `messages_en.properties`.

| Layer / package | File | Change |
| --------------- | ---- | ------ |
| `adapter.in` | `SupportedLocales.java` | Add `ca` and `eu` to `ALL`. |
| resources | `i18n/messages_ca.properties`, `i18n/messages_eu.properties` (new) | All the keys of `messages.properties`. |
| resources | `i18n/messages*.properties` | `language.ca=Català` and `language.eu=Euskara` in every bundle; each language is named in its own language, like `language.es`/`language.en`. |
| templates | `fragments/language.html` | List `{'es', 'en', 'ca', 'eu'}`, checked against `SupportedLocales` by `LanguageSelectorTests`. |
| `adapter.in.web` | `WebFormat.java` | `money`/`signedMoney` follow the active language. New `dateTime(Instant)`. `initials` upper-cases with the active language. |
| templates | `accounts/detail.html` | `${@fmt.dateTime(t.occurredOn())}` instead of `#temporals.format(…, 'dd/MM/yyyy HH:mm')`. |
| tests | `MessageBundlesTests`, `LanguageSelectorTests`, `WebFormatTests`, `LocaleResolutionTests`/`LocaleRequestTests` | New guards and per-language cases. |
| docs | `openapi.yaml`, `CHANGELOG.md`, ADR 0029, `docs/contracts/internationalization.md` | Four languages; formats by language. |

Technical decisions:

- **Formatting locale.** `WebFormat` maps the request language (`LocaleContextHolder.getLocale()`) to a regional locale: `es`→`es-ES`, `en`→`en-GB`, `ca`→`ca-ES`, `eu`→`eu-ES`. An unknown language falls back to `es-ES`. The map stays in `WebFormat` because formatting is a web concern; `SupportedLocales` keeps listing only languages.
- **Amounts.** The separators and the symbol position come from `NumberFormat.getCurrencyInstance(regional)`. Grouping is always on, because CLDR `es` does not group four digits (`1000,00 €`); the current code already works around that. The Spanish output must stay byte-for-byte the same (`1.000,00 €`, plain space, `−` U+2212 for negatives), so the existing `WebFormatTests` act as characterisation tests. English gives `€1,000.00` and `−€25.00`.
- **Dates.** One explicit pattern per language, so the output is predictable and testable: `dd/MM/yyyy HH:mm` for es, ca and en, and `yyyy/MM/dd HH:mm` for eu. The JDK's localized styles give `26/3/7` in Basque and `3/7/26, 9:05 AM` in `en`, which is why they are not used. Dates are shown in the server's zone (`ZoneId.systemDefault()`), as today.
- **Apostrophes.** Catalan elides with `'` (`l'import`, `d'accés`). `MessageFormat` needs them doubled in texts with `{n}`, and must not get them doubled in texts without arguments (#224, #225). A new guard in `MessageBundlesTests` turns that into a failing test.
- **Basque word order.** Texts with arguments are translated as whole sentences, and `{0}`/`{1}` go where Basque needs them. No text may be built by concatenation: `TemplatesTextTests` already enforces it.

## Tasks

### [x] T1 — Guard: apostrophes in texts with arguments (~5 min)

- **Layer:** tests
- **Files:** `src/test/java/com/dawnrock/ddd/config/MessageBundlesTests.java`
- **Depends on:** —
- **What to do:**
  1. Add a parameterised test over every bundle. In a text with `{n}`, every `'` is doubled (`''`). In a text without `{n}`, there is no `''`.
  2. Add a test that every language in `SupportedLocales.all()` other than `es` has its `messages_<lang>.properties`. That is the reverse of `everyTranslationIsForASupportedLanguage`. Today the Javadoc of `SupportedLocales` promises it, but nothing checks it.
  3. Sabotage both tests (one lone `'` in a text with `{0}`, and `fr` added to the list), see them fail, then revert.
- **Acceptance criteria:**
  - [x] The new tests pass with the current es/en bundles and fail with the sabotage.

### [x] T2 — Catalan (~10 min)

- **Layer:** adapter.in · resources · templates
- **Files:** `i18n/messages_ca.properties` (new), `i18n/messages*.properties` (`language.ca`), `SupportedLocales.java`, `fragments/language.html`, `LocaleResolutionTests`
- **Depends on:** T1
- **What to do:**
  1. Test first. `Accept-Language: ca-ES,ca;q=0.9` resolves to `ca`, and `?lang=ca` stores `ca` in the cookie. `SupportedLocales.bestMatch("ca")` gives `ca`.
  2. Add `Locale.of("ca")` to `SupportedLocales.ALL` and `'ca'` to the selector list.
  3. Translate `messages.properties` into `messages_ca.properties`, in the same order and with the same section comments. Add `language.ca=Català` to every bundle.
- **Acceptance criteria:**
  - [x] `MessageBundlesTests` (exact keys, no blanks, apostrophes) and `LanguageSelectorTests` pass with `ca`.
  - [x] `GET /login?lang=ca` renders `<html lang="ca">` with Catalan texts.
- **Deviation:** Spring applies `MessageFormat` whenever a call carries arguments, even if the text has no `{n}`. A single apostrophe in such a text would vanish (`d'Auth0` → `dAuth0`). `ErrorCatalogueTests` now renders every sample error in every supported language and checks that its apostrophes survive. This was validated by sabotage.

### [x] T3 — Basque (~10 min)

- **Layer:** adapter.in · resources · templates
- **Files:** `i18n/messages_eu.properties` (new), `i18n/messages*.properties` (`language.eu`), `SupportedLocales.java`, `fragments/language.html`, `LocaleResolutionTests`
- **Depends on:** T2
- **What to do:**
  1. Do the same as T2 for `eu` (`language.eu=Euskara`).
  2. Write texts with `{n}` as whole Basque sentences, never in the Spanish word order.
  3. Check with Playwright that the selector with four languages fits in the mobile header (375 px: `ES · EN · CA · EU`) and on the login doors screen (`.language-corner`) without wrapping or horizontal scroll. Adjust the CSS only if it does not fit.
- **Acceptance criteria:**
  - [x] The bundle and selector tests pass with `eu`.
  - [x] `GET /login?lang=eu` renders `<html lang="eu">` with Basque texts.
  - [x] Screenshot at 375 px and at `md` width without overflow.
- **Result:** at 375, 768 and 1280 px the selector stays on one line, 44 px high, and `scrollWidth` equals the viewport, both on the doors screen and in the header. The CSS needed no changes.

### [x] T4 — Amounts by language (~10 min)

- **Layer:** adapter.in
- **Files:** `adapter/in/web/WebFormat.java`, `WebFormatTests.java`
- **Depends on:** T3
- **What to do:**
  1. Tests first, one case per language for `money`, `signedMoney` and a negative amount:
     - es and ca: `1.000,00 €`;
     - en: `€1,000.00` and `−€25.00`;
     - eu: `1.000,00 €`.
     The current Spanish tests must pass unchanged.
  2. Add the `es/en/ca/eu → es-ES/en-GB/ca-ES/eu-ES` map, falling back to `es-ES`. Build the number and the symbol position from the regional currency format, with grouping forced. Upper-case `initials` with the regional locale.
- **Acceptance criteria:**
  - [x] `WebFormatTests` covers the four languages, and the old Spanish expectations are unchanged.
  - [x] Sabotage: with the fixed `SPANISH` locale back in place, the English case fails.
- **Note:**
  - The Spanish tests now set `es` explicitly. They used to pass only because the format was fixed, and the JVM running the tests is in English. Their expected values are unchanged.
  - Four English notice tests in `Deposit`, `Transfer` and `WithdrawalWebControllerTests` pinned the old Spanish format (`Deposit of 50,00 €`). They now expect the British one (`Deposit of €50.00`).

### [x] T5 — Dates by language (~10 min)

- **Layer:** adapter.in · templates
- **Files:** `adapter/in/web/WebFormat.java`, `WebFormatTests.java`, `templates/accounts/detail.html`
- **Depends on:** T4
- **What to do:**
  1. Tests first for `dateTime(Instant)`, in the system zone: es, ca and en give `07/03/2026 09:05`, and eu gives `2026/03/07 09:05`.
  2. Implement the pattern per language. In `detail.html`, replace `#temporals.format(t.occurredOn(), 'dd/MM/yyyy HH:mm')` with `${@fmt.dateTime(t.occurredOn())}`, keeping the prototype value.
  3. Remove the `DATE_PATTERN` exception from `TemplatesTextTests` if no template uses a date pattern any more.
- **Acceptance criteria:**
  - [x] The four languages are tested, and the account detail in `?lang=eu` shows `2026/…`.
  - [x] `TemplatesTextTests` passes.

### [x] T6 — End-to-end: screens and REST errors in ca/eu (~10 min)

- **Layer:** tests
- **Files:** `LocaleRequestTests` (or the existing web/REST integration test that covers `en`)
- **Depends on:** T5
- **What to do:**
  1. A REST error (e.g. 404 for an unknown account) with `Accept-Language: ca` and `eu` gives the title and detail from the matching bundle. Its `code` is unchanged.
  2. The account list with `?lang=ca` and `?lang=eu`: page texts in that language, and the amount formatted (`1.000,00 €`).
  3. Walk through the main screens with Playwright in ca and eu: login doors, sign-up, accounts, detail, transfer, error page. Look for a key shown raw (`??key_ca??`) or a text left in Spanish.
- **Acceptance criteria:**
  - [x] The integration tests pass for `ca` and `eu`.
  - [x] The Playwright walk-through finds no untranslated text.
- **Result:**
  - Tests added to `RestErrorsInEnglishTests` (404 and 422 in ca and eu) and to `AccountListControllerTests` (`?lang=` en, ca and eu: texts and amounts).
  - Playwright in ca and eu covered the doors, sign-up step 1, a failed login, the admin list, opening an account, the account detail, a transfer to the same account (domain error), a deposit (notice and date) and the 404 page. It found no raw keys or Spanish texts.
  - With the running jar, the 401 from the security chain is also in ca and eu.

### [x] T7 — Docs and project status (~10 min)

- **Layer:** docs
- **Files:** `docs/api/openapi.yaml`, `docs/api/CHANGELOG.md`, `docs/adr/0029-internationalization.md`, `docs/contracts/internationalization.md`, `docs/ia/*.md`
- **Depends on:** T6
- **What to do:**
  1. OpenAPI: in the `AcceptLanguage` parameter, list `es` (default), `en`, `ca` and `eu`, and add `catalan`/`basque` examples. Bump `info.version` 2.5.0 → 2.5.1 (patch: the contract does not change, only its description; confirm with `oasdiff breaking`). Add the CHANGELOG entry, and run `npx @redocly/cli lint` and `node scripts/contract-test.mjs`.
  2. ADR 0029 and the contract: four languages, the regional locale map, and the date patterns.
  3. Project status:
     - `estado-del-proyecto.md`: issue status and next step;
     - `decisiones.md`: British English formats, and the Basque year-first date;
     - `pendientes.md`: remove the "formats still Spanish" item, and keep the native review of ca/eu;
     - `historial.md`: a row for this issue.
- **Acceptance criteria:**
  - [x] Redocly lint has no errors, and the CI version check passes.
  - [x] `docs/ia/` is updated.

### [x] T8 — Review fixes (~10 min)

- **Layer:** adapter.in · tests · docs
- **Files:** `WebFormat.java`, `WebFormatTests.java`, `MessageBundlesTests.java`, `ErrorCatalogueTests.java`, `docs/ia/pendientes.md`
- **Depends on:** T7
- **What to do:** fix the minor findings of the `revisor-ddd` review that are cheap and useful, and record the rest in `pendientes.md`.
  1. **One formatting country per supported language:** a guard checks it through the package-private `WebFormat.regional(language)`. Comparing amounts was not enough: Basque falls back to Spanish with the same amount format, and the sabotage showed it.
  2. **Letter currency symbols:** a symbol made of letters placed before the number carries a non-breaking space (`CHF 1,000.00`).
  3. **`{n}` detection:** both guards use `\{\d+[,}]`, which also recognises `{0,choice,…}`.
- **Acceptance criteria:**
  - [x] Sabotage: removing `eu` from the map makes `WebFormatTests` fail.
  - [x] `./mvnw verify` is green.

## Global acceptance criteria

**Specific:**

- [x] With `?lang=ca` and `?lang=eu`, every screen is in that language, and the REST API answers errors in that language with `Accept-Language: ca` / `eu`.
- [x] Amounts and dates use the format of the active language, with tests for each of the four languages. Spanish output is unchanged.
- [x] The selector shows four languages: codes on mobile, full names from `md` up, with no overflow.
- [x] The native-speaker review is noted in the PR as pending, and kept in `pendientes.md`.

**Fixed:**

- [x] All tasks and their criteria are checked.
- [x] `./mvnw verify` ends in `BUILD SUCCESS` (JUnit + ArchUnit).
- [x] `./mvnw spring-boot:run` starts and `GET /actuator/health` returns `{"status":"UP"}`.
- [x] The phase architecture is respected (hexagonal: dependencies point to the hexagon), verified by ArchUnit.
- [x] The domain only depends on the JDK (rule D1, which also rejects Lombok; ADR 0009 and 0026), verified by ArchUnit.
- [x] New tests follow `src/test/CLAUDE.md` (method name in English camelCase + `@DisplayName` in Spanish).
- [x] No dependencies added beyond the planned ones (or justified in an ADR).
- [x] If the API changes: `docs/api/openapi.yaml` reflects it with `info.version` bumped per ADR 0014 and an entry in `docs/api/CHANGELOG.md`, `npx @redocly/cli lint docs/api/openapi.yaml` has no errors and `node scripts/contract-test.mjs` passes.
- [x] Any new business term is in `docs/dominio/glosario.md` (n/a: no new business terms).
- [x] Documentation written or changed by this plan is in English.
- [x] Project status updated: issue status and next step in `docs/ia/estado-del-proyecto.md` (kept short), new decisions in `decisiones.md`, pending items in `pendientes.md` and a row in `historial.md`.

## Risks and open questions

- **Translation quality.** Claude writes the first version. A native speaker must review it before it counts as final, especially the Basque, and the legal and sign-up condition texts.
- **Server time zone.** Dates are formatted in the server's zone, which is UTC on Render. This plan keeps that behaviour. Showing them in `Europe/Madrid` would be a separate issue.
- **Other sessions merging into `Hexagonal`.** New keys added meanwhile will make `MessageBundlesTests` fail for `ca`/`eu` until they are translated. Merge `origin/Hexagonal` before T2, again before T7, and before opening the PR.
