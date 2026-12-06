# Plan: Dates in Madrid time on the web (configurable display time zone)

- **Issue:** [#238](https://github.com/dawnrock/Proyect-DDD-Claude/issues/238)
- **Type:** feature
- **Phase:** 2 · Hexagonal architecture
- **Base branch:** `Hexagonal`
- **Date:** 2026-12-06
- **Status:** done
- **Total estimate:** ~27 min (4 tasks; T4 from the review)

## Goal

Dates and times shown on the web must be in Madrid time (`Europe/Madrid`, with daylight saving time), not in the server's zone. On Render the server runs in UTC, so today a transaction made at 10:00 in Madrid shows as 09:00 (08:00 in summer). The display zone becomes a setting of the web adapter, `Europe/Madrid` by default; only how an `Instant` is shown changes.

### Out of scope

- A zone per user or picked up from the browser.
- Changing the JVM zone (`TZ` / `user.timezone`): the choice is made in the presentation, not in the process.
- The domain, persistence and REST API: they keep `Instant` (UTC) and ISO-8601 with offset.

## Context

`WebFormat.dateTime` (added in #226) is the only place where the web turns an `Instant` into text (`accounts/detail.html`, `${@fmt.dateTime(t.occurredOn())}`); it uses `ZoneId.systemDefault()`. The CLI adapter shows no dates. No other web test asserts a rendered date, so only `WebFormatTests` depends today on the zone of the machine that runs it.

The zone is injected into `WebFormat` with `@Value("${app.display-time-zone:Europe/Madrid}") ZoneId`: one value, used by one class, with a default, the same style as `SignUpController` (`app.auth.local`). A `@ConfigurationProperties` record would need `@EnableConfigurationProperties` in every slice test that imports `WebFormat` (five of them) for no gain. `application.properties` declares it explicitly as `app.display-time-zone=${APP_DISPLAY_TIME_ZONE:Europe/Madrid}`, like the other environment-backed settings.

Building blocks: none from the domain; it is an inbound web adapter (`adapter.in.web`) and its configuration. Lombok/Immutables: not involved.

| Layer / package | File | Change |
| --------------- | ---- | ------ |
| `adapter.in.web` | `src/main/java/com/dawnrock/ddd/adapter/in/web/WebFormat.java` | Receives the display `ZoneId`; `dateTime` uses it instead of `ZoneId.systemDefault()` |
| tests | `src/test/java/com/dawnrock/ddd/adapter/in/web/WebFormatTests.java` | Fixed UTC instants; winter and summer cases; no dependency on the machine's zone |
| config | `src/main/resources/application.properties` | `app.display-time-zone=${APP_DISPLAY_TIME_ZONE:Europe/Madrid}` |
| tests | `src/test/java/com/dawnrock/ddd/adapter/in/web/WebFormatZoneConfigTests.java` (new) | `ApplicationContextRunner`: the property is read, and the default is `Europe/Madrid` |
| docs | `docs/ia/*.md`, `docs/deploy/render.md` | Status, decision, resolved pending item, optional env var |

## Tasks

### [x] T1 — `WebFormat` shows dates in a given zone (~10 min)

- **Layer:** adapter.in
- **Files:** `src/main/java/com/dawnrock/ddd/adapter/in/web/WebFormat.java`, `src/test/java/com/dawnrock/ddd/adapter/in/web/WebFormatTests.java`
- **Depends on:** —
- **What to do:**
  1. Test first in `WebFormatTests`: build `WebFormat` with `ZoneId.of("Europe/Madrid")`. Add `aWinterTransactionIsShownInMadridTime` (`2026-01-15T09:00:00Z` → `15/01/2026 10:00`) and `aSummerTransactionIsShownInMadridSummerTime` (`2026-07-15T09:00:00Z` → `15/07/2026 11:00`). Rewrite `aDateFollowsTheFormatOfTheLanguage` with a fixed instant (`2026-03-07T08:05:00Z` keeps the expected `07/03/2026 09:05`) instead of `ZoneId.systemDefault()`, and drop "en la zona del servidor" from its `@DisplayName`.
  2. Add a `ZoneId displayZone` field and constructor parameter `@Value("${app.display-time-zone:Europe/Madrid}") ZoneId displayZone`; `dateTime` formats `instant.atZone(displayZone)`. Update the Javadoc (no more "#238 la cambiará").
- **Acceptance criteria:**
  - [x] `./mvnw test -Dtest=WebFormatTests` passes, including 09:00 UTC → 10:00 in January and 11:00 in July.
  - [x] It also passes with `-Duser.timezone=America/New_York` (no test depends on the machine's zone).
  - [x] `grep -rn systemDefault src` finds nothing.

### [x] T2 — The display zone comes from the configuration (~10 min)

- **Layer:** config
- **Files:** `src/main/resources/application.properties`, `src/test/java/com/dawnrock/ddd/adapter/in/web/WebFormatZoneConfigTests.java` (new)
- **Depends on:** T1
- **What to do:**
  1. Test first: an `ApplicationContextRunner` with `WebFormat`, `ErrorMessages` and a `MessageSource` bean (same basename as `WebFormatTests`). With `app.display-time-zone=America/New_York`, `2026-01-15T09:00:00Z` → `15/01/2026 04:00` (a zone that differs from UTC, so the test cannot pass by chance); without the property → `10:00` (`Europe/Madrid` default). An invalid zone (`Mars/Olympus`) makes the context fail to start.
  2. Add to `application.properties`, with a Spanish comment like the others: `app.display-time-zone=${APP_DISPLAY_TIME_ZONE:Europe/Madrid}` (#238: zone in which the web shows dates; domain and API stay in UTC).
- **Acceptance criteria:**
  - [x] `./mvnw test -Dtest=WebFormatZoneConfigTests` passes (configured zone, default zone, invalid zone fails at startup).
  - [x] `./mvnw verify` is green (the web slice tests that `@Import(WebFormat.class)` still start: the `@Value` default covers them).

### [x] T3 — Documentation and project status (~5 min)

- **Layer:** docs
- **Files:** `docs/ia/estado-del-proyecto.md`, `docs/ia/pendientes.md`, `docs/ia/decisiones.md`, `docs/ia/historial.md`, `docs/deploy/render.md`
- **Depends on:** T2
- **What to do:**
  1. `pendientes.md`: remove the "Time zone (#238)" item.
  2. `decisiones.md`: the web shows dates in `app.display-time-zone` (`Europe/Madrid` by default); the JVM zone is not touched, domain/persistence/API stay in UTC.
  3. `render.md`: mention the optional `APP_DISPLAY_TIME_ZONE` variable (not needed for Madrid).
  4. `estado-del-proyecto.md` and a row in `historial.md` with the PR.
- **Acceptance criteria:**
  - [x] The CI status-file check passes; the new text is in English.

### [x] T4 — Review fixes (~2 min)

- **Layer:** tests
- **Files:** `src/test/java/com/dawnrock/ddd/adapter/in/web/WebFormatZoneConfigTests.java`
- **Depends on:** T3
- **What to do:**
  1. `revisor-ddd` (minor): the unknown-zone test only checked `hasFailed()`, so any other startup failure would also pass it. It now checks that the root cause names `Mars/Olympus`.
- **Acceptance criteria:**
  - [x] `./mvnw test -Dtest=WebFormatZoneConfigTests` passes.

## Global acceptance criteria

**Specific:**

- [x] A transaction at 09:00 UTC is shown as 10:00 in winter and 11:00 in summer, with tests for both.
- [x] The zone is read from `app.display-time-zone`, `Europe/Madrid` by default.
- [x] Tests do not depend on the zone of the machine that runs them.
- [x] The REST API still returns ISO-8601 instants (no change in `adapter.in.rest`).

**Fixed:**

- [x] All tasks and their criteria are checked.
- [x] `./mvnw verify` ends in `BUILD SUCCESS` (JUnit + ArchUnit).
- [x] `./mvnw spring-boot:run` starts and `GET /actuator/health` returns `{"status":"UP"}`.
- [x] The phase architecture is respected (hexagonal: dependencies point to the hexagon), verified by ArchUnit.
- [x] The domain only depends on the JDK (rule D1, which also rejects Lombok; ADR 0009 and 0026), verified by ArchUnit.
- [x] New tests follow `src/test/CLAUDE.md` (method name in English camelCase + `@DisplayName` in Spanish).
- [x] No dependencies added beyond the planned ones (or justified in an ADR).
- [x] If the API changes: n/a (the REST API does not change).
- [x] Any new business term is in `docs/dominio/glosario.md`: n/a (display zone is a presentation setting, not a business term).
- [x] Documentation written or changed by this plan is in English.
- [x] Project status updated: issue status and next step in `docs/ia/estado-del-proyecto.md` (kept short), new decisions in `decisiones.md`, pending items in `pendientes.md` and a row in `historial.md`.

## Risks and open questions

- **`String` → `ZoneId` conversion in `@Value`:** Spring converts it through `ZoneId.of(String)`; if it did not, inject a `String` and call `ZoneId.of` in the constructor. T2's invalid-zone test covers both.
- **Property name:** the plan uses `app.display-time-zone`, as suggested in the issue. `app.web.display-time-zone` would group it with future web settings; change it now if preferred.
- **Ambiguous hour on the autumn change:** 02:00–03:00 happens twice on the last Sunday of October; the web would show the same text for two different instants. Accepted (the format has no offset).
