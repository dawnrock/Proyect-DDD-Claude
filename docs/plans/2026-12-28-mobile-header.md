# Plan: the header fits on a phone

- **Issue:** [#300](https://github.com/dawnrock/Proyect-DDD-Claude/issues/300)
- **Type:** fix
- **Phase:** 2 · Hexagonal architecture
- **Base branch:** `Hexagonal`
- **Date:** 2026-12-28
- **Status:** in progress
- **Total estimate:** ~20 min (3 tasks)

## Goal

With a session open, the header can be wider than the screen, and then the whole page scrolls sideways. Current behaviour: the administrator overflows below about 400 px (77 px too wide at 320), and a customer with a 30-character username, the longest allowed, overflows on every phone (84 px at 430). Expected: no page overflows because of the header between 320 and 1280 px, with any valid username and in the four languages.

### Out of scope

- A folding («hamburger») menu: it hides four things behind a tap and needs JavaScript or a new component.
- The order and the content of the header, the language selector and the header without a session, which already fit.

## Context

What was measured with the real application and what the design rests on:

- **Two causes.** The labels «Libro mayor» and «Cerrar sesión» take up the width, and the username neither shrinks nor wraps (a flex item does not get narrower than its content without `min-width: 0`).
- **Below 576 px the two labels are hidden from sight, not from the page.** Only the icon is seen, and the text stays as the accessible name (a CSS class, `header-label`, with the technique of Bootstrap's `visually-hidden`). `d-none` would take it away from the screen reader. The language selector already shortens its names on a phone (#223).
- **The icons take a 44 × 44 px target,** like the rest of the buttons of the web.
- **The username is cut with an ellipsis at any width** and carries its full text in `title`. At 320 px, with the administrator's link, only its first letters fit.
- **Alternative discarded:** letting the header wrap. It takes a third line (147 px instead of 103) and still overflows with a long username.
- Trying these styles over the running application gave no overflow at 320, 360, 390, 430, 576, 768 and 1280 px, in Spanish and Basque, with usernames of 5, 30 and 50 characters.
- The project has no browser tests in the CI, so JUnit pins the markup the styles rest on and the widths are measured in a browser when implementing.

| Layer / package | File | Change |
| --------------- | ---- | ------ |
| `adapter.in.web` (templates) | `src/main/resources/templates/fragments/layout.html` | Classes `header-actions`, `header-user` and `header-label`; `title` on the username |
| static | `src/main/resources/static/css/app.css` | The header's rules |
| tests | `src/test/java/com/dawnrock/ddd/adapter/in/web/AccountListControllerTests.java`, `GeneralLedgerHeaderLinkTests.java` | The markup |

## Tasks

### [x] T1 — The markup says what can be shortened (~7 min)

- **Layer:** adapter.in
- **Files:** `layout.html`, `AccountListControllerTests`, `GeneralLedgerHeaderLinkTests`
- **Depends on:** —
- **What to do:**
  1. Red: the logout button and the ledger link have their text inside `header-label`, in the page and without `aria-hidden`; the username is inside `header-user` and in its `title`.
  2. Green: add the classes and the `title` to the fragment.
- **Acceptance criteria:**
  - [x] The new tests fail before the change and pass after it.
  - [x] The text «Cerrar sesión» and «Libro mayor» is still in the HTML in the four languages.

### [x] T2 — The styles (~8 min)

- **Layer:** adapter.in
- **Files:** `app.css`
- **Depends on:** T1
- **What to do:**
  1. Let `header-actions`, its form and `header-user` shrink (`min-width: 0`); ellipsis on the username; the link and the button do not shrink.
  2. Below 576 px: `header-label` hidden from sight only, 44 × 44 px targets and a smaller gap.
  3. Measure it in the browser, before and after, with the application running.
- **Acceptance criteria:**
  - [x] No overflow at 320, 360, 390, 430, 576, 768 and 1280 px, in the four languages, as administrator and as customer, with usernames of 5 and 30 characters.
  - [x] Below 576 px, the link and the button measure at least 44 × 44 px and keep their accessible name.
  - [x] From 576 px up, both labels are seen.

### [x] T3 — Documentation (~5 min)

- **Layer:** docs
- **Files:** `docs/ia/pendientes.md`, `decisiones.md`, `historial.md`, `estado-del-proyecto.md`
- **Depends on:** T2
- **What to do:**
  1. Remove the pending note «Header on a phone», record the decision (icons only below 576 px) and update the status.
- **Acceptance criteria:**
  - [x] `node scripts/check-analysis-docs.mjs` passes and the pending note is gone.

## Global acceptance criteria

**Specific:**

- [ ] No page with a session scrolls sideways on a phone because of the header.
- [ ] A screen reader still reads «Libro mayor» and «Cerrar sesión» on a phone.

**Fixed:**

- [ ] All tasks and their criteria are checked.
- [ ] `./mvnw verify` ends in `BUILD SUCCESS` (JUnit + ArchUnit + static analysis).
- [ ] `./mvnw spring-boot:run` starts and `GET /actuator/health` returns `{"status":"UP"}`.
- [ ] The phase architecture is respected (layers: each layer only uses the one below / hexagonal: dependencies point to the hexagon), verified by ArchUnit.
- [ ] The domain only depends on the JDK (rule D1, which also rejects Lombok; ADR 0009 and 0026), verified by ArchUnit.
- [ ] New tests follow `src/test/CLAUDE.md` (method name in English camelCase + `@DisplayName` in Spanish).
- [ ] No dependencies added beyond the planned ones (or justified in an ADR).
- [ ] If the API changes: `docs/api/openapi.yaml` reflects it with `info.version` bumped per ADR 0014 and an entry in `docs/api/CHANGELOG.md`, `npx @redocly/cli lint docs/api/openapi.yaml` has no errors and `node scripts/contract-test.mjs` passes (otherwise, "n/a").
- [ ] Every new user-facing text has its key in `i18n/messages.properties` and in every `messages_*.properties` (ADR 0029).
- [ ] Public and protected production code has its Javadoc in Spanish (ADR 0036; Checkstyle).
- [ ] If it touches security: `docs/arquitectura/threat-model.md` updated (ADR 0030; otherwise, "n/a").
- [ ] Any new business term is in `docs/dominio/glosario.md`.
- [ ] Documentation written or changed by this plan is in English.
- [ ] Project status updated: issue status and next step in `docs/ia/estado-del-proyecto.md` (kept short), new decisions in `decisiones.md`, pending items in `pendientes.md` and a row in `historial.md`.

## Risks and open questions

- An icon alone is less clear than a word. The door with an arrow is the usual sign for signing out; the book for the ledger is only seen by the administrator.
- On a desktop, a username close to 30 characters can also be cut in the administrator's header. Its full text is in `title`.
- Nothing in the CI measures widths: a new item in the header could overflow again. It is noted in the decision, so that the next change measures it.
- No open questions.
