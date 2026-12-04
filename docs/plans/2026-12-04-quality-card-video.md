# Plan: Video 5 · Quality card with real repository data

- **Issue:** [#194](https://github.com/dawnrock/Proyect-DDD-Claude/issues/194) (part of [#189](https://github.com/dawnrock/Proyect-DDD-Claude/issues/189))
- **Type:** feature
- **Phase:** 2 · Hexagonal architecture
- **Base branch:** `Hexagonal`
- **Date:** 2026-12-04
- **Status:** in progress
- **Total estimate:** ~90 min (6 tasks), in two parts

## Goal

A short video (~35 s) with the project's quality and security figures, built from **a template with variables** that a script fills in from the repository, so it is rebuilt when the figures change. Same series rules (monA Bank brand, burnt-in subtitles, the user's HeyGen avatar voice, the same music with its drop after the closing line).

**Two parts (the user's decision of 2026-12-04, «Todo ahora, voz en enero»):** December's HeyGen free speech is used up, so this PR delivers the script, the data script, the template and a draft render timed with the Kokoro draft voice, and does **not** close #194; the final voice and render go in a second PR in January.

### Out of scope

- The #189 release.

## Context

- **The narration says no figure:** the numbers are only on screen, filled in from `data.json`; the voice, generated once, never goes out of date.
- **Data and where it comes from** (`portfolio/video/ficha-calidad/collect.mjs`, which fails if one is missing):

| Figure | Source |
| ------ | ------ |
| Tests | the Surefire reports of the last `./mvnw verify` (`target/surefire-reports/TEST-*.xml`, sum of `tests`) |
| ArchUnit rules | `@ArchTest` in `HexagonalArchitectureTests`, `DomainIsolationTests` and `AdapterTestIsolationTests` |
| Static analysis | Checkstyle, PMD/CPD, SpotBugs with Find Security Bugs (`pom.xml`); PMD baseline entries (`pmd-baseline.properties`) |
| OWASP Top 10 | the map of `docs/arquitectura/threat-model.md` (ADR 0030): categories with analysed threats and the ones that do not apply |
| Contract | `info.version` of `docs/api/openapi.yaml`; Schemathesis in the CI (ADR 0013) |
| Languages | `src/main/resources/i18n/messages*.properties` |
| ADRs, closed issues, merged PRs | `docs/adr/0*.md`; GitHub search API (`gh api`) |
| Stack | Java and Spring Boot versions of `pom.xml` |

## Tasks

### [x] T1 — `collect.mjs` and `data.json` (~20 min)

- **Layer:** docs (tooling)
- **Acceptance criteria:**
  - [x] Two runs without changes to the repository give the same `data.json` (issue criterion: checked with `diff`); it fails with a clear message when a source is missing.

### [x] T2 — Script and storyboard (~10 min)

- **Acceptance criteria:**
  - [x] Every on-screen claim maps to a row of the table above; the OWASP frame says «analysed in the threat model», never that the project «complies with» the Top 10 (issue #194 rule). 7 frames, about 35 s, no figure in the narration.

### [x] T3 — Template and scenes (~30 min)

- **Acceptance criteria:**
  - [x] `hyperframes check` without errors; figures counted up from `DATA`; key frames reviewed with snapshots (the OWASP list became one column and the contract block moved left, so nothing leaves the frame or overlaps).

### [x] T4 — Draft render with the draft voice (~10 min)

- **Acceptance criteria:**
  - [x] Draft MP4 1920×1080 (0:38) shared with the user; labelled as draft.

### [x] T5 — Docs of part 1 (~5 min)

- **Acceptance criteria:**
  - [x] `docs/ia/*` say #194 waits for January's voice; the PR says «Refs #194», not «Closes».

### [ ] T6 — Part 2 (January): HeyGen voice and final render

- **Acceptance criteria:**
  - [ ] `heygen-voice.mjs` voice, `collect.mjs` run again, final MP4, issue closed.

## Global acceptance criteria

**Specific:**

- [ ] Template in `portfolio/video/ficha-calidad/` and a script that fills it in and renders it to an MP4 1920×1080 (issue criterion).
- [ ] Running the script twice without changes in the repo gives the same figures (issue criterion).
- [ ] monA Bank brand; reviewed by the user (draft now, final in January).

**Fixed:**

- [ ] All tasks and their criteria are checked (T6 in part 2).
- [ ] `./mvnw verify` ends in `BUILD SUCCESS` (JUnit + ArchUnit).
- [ ] `./mvnw spring-boot:run` starts and `GET /actuator/health` returns `{"status":"UP"}`.
- [ ] The phase architecture is respected: n/a (no Java changes), still verified by ArchUnit.
- [ ] The domain only depends on the JDK: n/a, still verified by ArchUnit.
- [ ] New tests follow `src/test/CLAUDE.md`: n/a.
- [ ] No dependencies added beyond the planned ones (or justified in an ADR).
- [ ] If the API changes: n/a.
- [ ] Any new business term is in `docs/dominio/glosario.md`: n/a.
- [ ] Documentation written or changed by this plan is in English (the video's working documents are in Spanish).
- [ ] Project status updated: `estado-del-proyecto.md`, `decisiones.md`, `pendientes.md` and a row in `historial.md`.

## Risks and open questions

- **Decided by the user (2026-12-04):** everything now, voice in January.
- The figures move while the project grows: the final render in January runs `collect.mjs` again.
