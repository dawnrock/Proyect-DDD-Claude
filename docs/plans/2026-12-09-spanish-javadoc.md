# Plan: Javadoc in Spanish — complete comments and a translated Javadoc site

- **Issue:** [#269](https://github.com/dawnrock/Proyect-DDD-Claude/issues/269)
- **Type:** feature
- **Phase:** 2 · Hexagonal architecture
- **Base branch:** `Hexagonal`
- **Date:** 2026-12-09
- **Status:** done
- **Total estimate:** ~120 min of Claude's time (14 tasks), plus the Haiku sub-agents' time

## Goal

Produce the project's **Javadoc in Spanish**: every public and protected element of `src/main/java` gets its comment (main description, `@param`, `@return`, `@throws`) in Spanish, like the existing ones, and the generated site shows its fixed texts ("Method Summary", "Parameters:", the search box…) in Spanish too. The missing comments are written by **sub-agents running the Haiku model**, one package batch at a time, and Claude reviews each batch. **No line of code changes**: only Javadoc comments are added, and a check proves it for each batch. The repository documentation (`docs/`, README, ADR, OpenAPI) stays in English.

### Out of scope

- Tests (`src/test`): not documented and not checked.
- Rewording the existing comments, except the ones doclint flags as broken (`no main description`, wrong `@param` names) and the known «línea» → «apunte» mismatch noted in `pendientes.md` (#259 review leftovers) when the batch touches that file.
- Publishing the site (GitHub Pages or similar): the site is built locally and in CI. A later issue can publish it.
- Translating `docs/`: it stays in English.

## Context

**Starting point (measured on 2026-12-09, `javadoc -Xdoclint:all,-html` over `src/main/java`):** 286 of 295 files already have Javadoc, in Spanish. There are 1144 warnings: 277 `no comment`, 595 `no @param`, 201 `no @return`, 53 `use of default constructor` and 18 `no main description`. By package: `domain.model` 326, `domain.service` 7, `application` 254, `application.listener` 11, `adapter.in` (root) 190, `adapter.in.rest` 173, `adapter.in.web` 113, `config` 63, the rest 7. No package has a `package-info.java`.

**Lombok and Javadoc.** The `javadoc` tool reads the source without running annotation processors, so it does not see the code Lombok generates. A class with `@RequiredArgsConstructor` looks like it has an implicit default constructor: that is where the 53 `use of default constructor` warnings come from, and the site would show a misleading no-argument constructor. Doclint has no narrower category than `missing`, and `@SuppressWarnings("doclint:missing")` (it works on Java 21; tried) silences the whole class. Decision proposed for the ADR: **the javadoc build runs doclint as `all,-missing`** (broken references, syntax, wrong tags still fail), and **completeness is guarded by Checkstyle** (already in `./mvnw verify`, no new dependency) with `MissingJavadocType`, `MissingJavadocMethod`, `JavadocType` and `JavadocMethod`: Checkstyle works on the source, so it never asks for a comment on what Lombok generates, and it checks record components (`@param` in the record's Javadoc).

**Spanish site (option 2, tried on Java 21).** Java 21's standard doclet only ships `de`, `ja` and `zh_CN` translations. Its labels live in two bundles of the `jdk.javadoc` module, `jdk/javadoc/internal/doclets/formats/html/resources/standard.properties` (369 keys) and `jdk/javadoc/internal/doclets/toolkit/resources/doclets.properties` (286 keys). Adding `standard_es.properties` and `doclets_es.properties` in a folder passed as `-J--patch-module=jdk.javadoc=<folder>` and running with `-locale es` makes the site use them: tried with three keys («Resumen de métodos», «Parámetros:», «Devuelve:»). The installed JDK is not touched. The English originals are taken from `openjdk/jdk21u` (the src.zip of this environment's JDK is missing) and kept next to the translations, so a JDK upgrade can be diffed key by key.

**How the comments are written (decision of the user, 2026-12-09).** One sub-agent per batch (Agent tool, `model: haiku`, `general-purpose`), batches of at most ~15 files of one package, run in parallel when they touch different files. Each sub-agent gets: the batch's files with their doclint warnings, `docs/dominio/glosario.md`, three well-documented files of the project as style examples, and these rules: Spanish; the ubiquitous language of the glossary; describe what the code shows, never invent business rules; no "Obtiene el…" for record-style accessors (say what the value means); `@param`/`@return`/`@throws` for every parameter, non-void return and declared or documented exception; **only add or complete `/** … */` comments, never touch code or other comments**. After each batch Claude runs a **comments-only check** (a scratch script, not committed: strip every comment from the file before and after and require identical token streams; any difference discards the file's change), the doclint count for that package, and reviews the diff (fully for `domain`, by sample elsewhere).

| Layer / package | File | Change |
| --------------- | ---- | ------ |
| docs | `docs/adr/0036-javadoc-in-spanish.md` | New ADR: Javadoc in Spanish, what is documented, how it is generated, Lombok, the Checkstyle guard |
| build | `pom.xml` | `maven-javadoc-plugin` (locale `es`, `--patch-module`, doclint `all,-missing`, `failOnWarnings`) |
| build | `src/javadoc/doclet-es/jdk/javadoc/internal/doclets/**/resources/*_es.properties` | Spanish translations of the doclet bundles, with the English originals beside them |
| build | `.github/workflows/ci.yml` | Step `./mvnw -B javadoc:javadoc` after `verify` |
| all of `src/main/java` | `**/*.java`, new `package-info.java` | Missing Javadoc comments, in Spanish |
| build | `checkstyle.xml`, `checkstyle-suppressions.xml` | Javadoc completeness checks, suppressed for `src/test` |
| docs | `CLAUDE.md`, `docs/ia/*` | Convention: Javadoc in Spanish; project status |

## Tasks

### [x] T1 — ADR 0036: Javadoc in Spanish (~10 min)

- **Layer:** docs
- **Files:** `docs/adr/0036-javadoc-in-spanish.md`, `docs/adr/README.md`
- **Depends on:** —
- **What to do:**
  1. Write the ADR with the decisions in Context: comments in Spanish (production code only, public and protected API, every package); the site in Spanish through `_es` bundles and `--patch-module`; doclint `all,-missing` in the javadoc build and completeness in Checkstyle, because of Lombok; comments written by Haiku sub-agents and reviewed by Claude; `maven-javadoc-plugin` justified (an Apache build plugin, not a runtime dependency).
  2. Add it to the ADR index.
- **Acceptance criteria:**
  - [x] The ADR states the four decisions and their alternatives (OpenRouter, English labels, post-processing the HTML).

### [x] T2 — Javadoc build in Spanish (~10 min)

- **Layer:** build
- **Files:** `pom.xml`, `src/javadoc/doclet-es/…/standard_es.properties`, `…/doclets_es.properties` (with a handful of keys for now), the English originals in `src/javadoc/jdk21-originals/` (outside the patched folder, so they never shadow the JDK's bundles)
- **Depends on:** T1
- **What to do:**
  1. Add `maven-javadoc-plugin` with `<locale>es</locale>`, `<additionalJOptions>` `-J--patch-module=jdk.javadoc=${project.basedir}/src/javadoc/doclet-es`, `<doclint>all,-missing</doclint>`, `<failOnWarnings>true</failOnWarnings>`, `<show>protected</show>`, Spanish `<doctitle>`/`<windowtitle>`, and Lombok on the processor path if the build needs it to resolve symbols.
  2. Copy the English originals from `openjdk/jdk21u` and create the `_es` files with the three keys already tried.
- **Acceptance criteria:**
  - [x] `./mvnw javadoc:javadoc` builds `target/reports/apidocs` and the method pages show «Parámetros:» and «Devuelve:».
  - [x] `./mvnw verify` stays green.

### [x] T3 — Translate `standard_es.properties` (~10 min, Haiku sub-agent)

- **Layer:** build
- **Files:** `src/javadoc/doclet-es/jdk/javadoc/internal/doclets/formats/html/resources/standard_es.properties`
- **Depends on:** T2
- **What to do:**
  1. A Haiku sub-agent translates all 369 keys to Spanish, keeping keys, `{0}` placeholders, HTML and `''` escapes intact.
  2. Claude checks with a scratch script that the key set and the placeholders of each key match the original, and reviews the labels that appear on the site.
- **Acceptance criteria:**
  - [x] Same keys and placeholders as the original; the generated site has no English labels from this bundle.

### [x] T4 — Translate `doclets_es.properties` (~10 min, Haiku sub-agent)

- **Layer:** build
- **Files:** `src/javadoc/doclet-es/jdk/javadoc/internal/doclets/toolkit/resources/doclets_es.properties`
- **Depends on:** T2
- **What to do:**
  1. Same as T3 for the 286 keys of `doclets.properties`.
- **Acceptance criteria:**
  - [x] Same keys and placeholders as the original; summaries, tables and tag headings of the site are in Spanish.

### [ ] T5 — Javadoc in CI (~5 min)

- **Layer:** build
- **Files:** `.github/workflows/ci.yml`
- **Depends on:** T2
- **What to do:**
  1. Add a step `./mvnw -B javadoc:javadoc` after `verify`, so a broken reference or a broken translation fails the build. Any action it adds is pinned by SHA (`check-pinned-actions.mjs`).
- **Acceptance criteria:**
  - [ ] The step runs in the PR's CI and is green.

### [x] T6 — Comments: `domain.model`, first half (~10 min, Haiku sub-agents)

- **Layer:** domain
- **Files:** `src/main/java/com/dawnrock/ddd/domain/model/**` (first half alphabetically, including the 8 files without any Javadoc)
- **Depends on:** T2
- **What to do:**
  1. Run the sub-agents on the batches; then the comments-only check, the doclint count of the package and a full review of the diff (domain: every comment read, glossary terms checked).
- **Acceptance criteria:**
  - [x] Comments-only check passes for every file; no `no comment`, `no @param` or `no @return` left in these files.
  - [x] `./mvnw verify` green.

### [x] T7 — Comments: `domain.model`, second half, and `domain.service` (~10 min, Haiku sub-agents)

- **Layer:** domain
- **Files:** rest of `domain/model/**`, `domain/service/**`
- **Depends on:** T6 (same review routine)
- **What to do:** as T6.
- **Acceptance criteria:** as T6, for these files.

### [x] T8 — Comments: `application` and `application.listener` (~10 min, Haiku sub-agents)

- **Layer:** application
- **Files:** `src/main/java/com/dawnrock/ddd/application/**`
- **Depends on:** T2
- **What to do:** as T6, with review by sample (input ports `*Commands`/`*Queries` and services read fully).
- **Acceptance criteria:** as T6, for these files.

### [x] T9 — Comments: `adapter.in` (root), `adapter.in.cli`, `adapter.in.scheduler` (~10 min, Haiku sub-agents)

- **Layer:** adapter.in
- **Files:** `src/main/java/com/dawnrock/ddd/adapter/in/*.java`, `adapter/in/cli/**`, `adapter/in/scheduler/**`
- **Depends on:** T2
- **What to do:** as T6, review by sample.
- **Acceptance criteria:** as T6, for these files.

### [x] T10 — Comments: `adapter.in.rest` (~10 min, Haiku sub-agents)

- **Layer:** adapter.in
- **Files:** `src/main/java/com/dawnrock/ddd/adapter/in/rest/**`
- **Depends on:** T2
- **What to do:** as T6, review by sample.
- **Acceptance criteria:** as T6, for these files.

### [x] T11 — Comments: `adapter.in.web`, `adapter.out`, `config` and `DddLabApplication` (~10 min, Haiku sub-agents)

- **Layer:** adapter.in · adapter.out · config
- **Files:** `adapter/in/web/**`, `adapter/out/**`, `config/**`, `DddLabApplication.java`
- **Depends on:** T2
- **What to do:** as T6, review by sample.
- **Acceptance criteria:** as T6, for these files.

### [x] T12 — `package-info.java` for every package (~10 min, Haiku sub-agent)

- **Layer:** all
- **Files:** one `package-info.java` per package under `src/main/java/com/dawnrock/ddd`, except the root one (ArchUnit only allows `DddLabApplication` outside the hexagon's packages, and `package-info` counts as a class)
- **Depends on:** T6-T11
- **What to do:**
  1. A sub-agent writes a short Spanish description of each package (its role in the hexagon, after `docs/arquitectura/fase-2-hexagonal.md`); Claude reviews all of them.
  2. Check that ArchUnit, Checkstyle and PMD accept the new files.
- **Acceptance criteria:**
  - [x] The site's overview lists every package with its description; `./mvnw verify` green.

### [x] T13 — Checkstyle guard for Javadoc completeness (~10 min)

- **Layer:** build
- **Files:** `checkstyle.xml`, `checkstyle-suppressions.xml`
- **Depends on:** T6-T12
- **What to do:**
  1. Add `MissingJavadocType` and `MissingJavadocMethod` (scope `protected`), `JavadocVariable` (public and protected constants), `JavadocType` (record components) and `JavadocMethod` (`@param`/`@return`/`@throws`), suppressed for `src/test` with a comment explaining why.
  2. Break it on purpose (remove one comment) to see `./mvnw verify` fail, then restore it.
- **Acceptance criteria:**
  - [x] `./mvnw verify` green with the guard; it fails when a public method loses its comment.
  - [x] `./mvnw javadoc:javadoc` ends with no warnings.

### [x] T14 — Convention and project status (~10 min)

- **Layer:** docs
- **Files:** `CLAUDE.md` (with the user's explicit approval), `docs/ia/estado-del-proyecto.md`, `docs/ia/decisiones.md`, `docs/ia/pendientes.md`, `docs/ia/historial.md`
- **Depends on:** T13
- **What to do:**
  1. `CLAUDE.md` conventions: Javadoc comments in Spanish; the command `./mvnw javadoc:javadoc` in the command list.
  2. Project status: #269 done; decision «Javadoc in Spanish» (ADR 0036) in `decisiones.md` and in the language agreement of `estado-del-proyecto.md`; a pending note to review the `_es` bundles against the originals when the JDK is upgraded; a row in `historial.md`.
- **Acceptance criteria:**
  - [x] `node scripts/check-project-status.mjs` passes.

## Global acceptance criteria

**Specific:**

- [x] `./mvnw javadoc:javadoc` builds the site with no warnings, and its fixed texts are in Spanish.
- [x] Every public and protected element of `src/main/java` has a Spanish Javadoc comment with its tags (Checkstyle guard green).
- [x] The comments-only check passed for every changed `.java` file: the PR changes no code.
- [ ] The CI runs the javadoc build (checked on the PR).

**Fixed:**

- [ ] All tasks and their criteria are checked (T5 on the PR's CI).
- [x] `./mvnw verify` ends in `BUILD SUCCESS` (JUnit + ArchUnit).
- [x] `./mvnw spring-boot:run` starts and `GET /actuator/health` returns `{"status":"UP"}`.
- [x] The phase architecture is respected (hexagonal: dependencies point to the hexagon), verified by ArchUnit.
- [x] The domain only depends on the JDK (rule D1, which also rejects Lombok; ADR 0009 and 0026), verified by ArchUnit.
- [x] New tests follow `src/test/CLAUDE.md` — n/a (no new tests; the guard is Checkstyle).
- [x] No dependencies added beyond the planned ones (or justified in an ADR): `maven-javadoc-plugin`, justified in ADR 0036.
- [x] If the API changes — n/a (no API change).
- [x] Any new business term is in `docs/dominio/glosario.md`.
- [x] Documentation written or changed by this plan is in English (the Javadoc comments are code comments, in Spanish by ADR 0036).
- [x] Project status updated: issue status and next step in `docs/ia/estado-del-proyecto.md` (kept short), new decisions in `decisiones.md`, pending items in `pendientes.md` and a row in `historial.md`.

## Risks and open questions

- **Quality of Haiku's comments:** it may write empty paraphrases or invent rules. Mitigation: strict prompt with examples and the glossary, full review of `domain`, review by sample elsewhere; a batch with poor results is redone by a new sub-agent with the review notes.
- **Translated bundles and JDK upgrades:** a new JDK may add or rename keys; missing ones fall back to English, never break the build. The English originals are kept to diff them (pending note in T14).
- **Search box texts:** some search texts of the site are built in JavaScript from the bundles; if any stays in English after T3-T4, it is listed in `pendientes.md` rather than patched in the HTML.
- **Size of the PR:** ~290 files with comments only. One commit per task keeps it reviewable package by package.
- **`CLAUDE.md`** only changes with the user's explicit approval (T14).
