# Plan: Bring the technical and functional analyses up to date

- **Issue:** [#296](https://github.com/dawnrock/Proyect-DDD-Claude/issues/296)
- **Type:** refactor (documentation)
- **Phase:** 2 · Hexagonal architecture
- **Base branch:** `Hexagonal`
- **Date:** 2026-12-28
- **Status:** done
- **Total estimate:** ~75 min (8 tasks)

## Goal

`docs/analysis/technical-analysis.md` and `functional-analysis.md` describe the project as it was after #103. They now state false things (data in memory, Immutables, HTTP Basic, no attempt limits) and miss everything built since: real persistence, Auth0, the outbox, currency quotes and the general ledger. After this plan both describe `Hexagonal` as it is today, and the CI notices the two kinds of drift that can be checked by a script. The application's code does not change.

### Out of scope

- `Monolithic`'s own version of both analyses (the branch is frozen).
- `docs/analysis/front-review-hexagonal.md`: a dated review, and `web-dev` uses it as such.
- Documents that tell history: the ADRs, `historial.md`, the frozen contracts, `fase-1-capas.md`, `comparativa-capas-hexagonal.md` (it already says what changed since) and the phase-1 section of `arquitectura-ia.md`.
- Translating the analyses: they stay in Spanish (`CLAUDE.md`).

## Context

What is wrong today, checked against the code on 2026-12-28:

- **Technical:** 22 cited classes no longer exist (`CheckingAccountCommands`, `CheckingAccountService` and four of its tests, eleven `*Def` types and `@ApplicationValue`, `SpringDomainEventPublisher`, `AccountWebControllerTests`, `ImmutablesSetupTests`, `JacksonImmutablesTests`), and `InMemoryUnitOfWork` is now a test double. `check-domain.mjs` was removed (ADR 0026), test and ArchUnit names are in camelCase, and the CI has steps the document does not mention.
- **Functional:** two of those classes, no rule after R32 (the glossary has R33-R46), and no Auth0 sign-in or sign-up, currency quotes, general ledger or languages.
- **Glossary and `fase-2-hexagonal.md`:** they say that the ports are implemented by `InMemory…` classes of `adapter.out.persistence`. Those live in `src/test`; production uses JPA. The label «Persistence (in memory)» is also in `hexagonal.svg`.

**Principle:** each analysis explains and links; it does not copy. Versions that Dependabot moves (Boot, Bootstrap, Checkstyle…) are written without the patch number or refer to `pom.xml`, and the detail of a decision stays in its ADR. That is less text to go stale.

| Layer / package | File | Change |
| --------------- | ---- | ------ |
| scripts | `scripts/check-analysis-docs.mjs` and its `.test.mjs`, `scripts/README.md` | New check |
| CI | `.github/workflows/ci.yml` | New step |
| docs | `docs/analysis/technical-analysis.md` | Rewritten section by section |
| docs | `docs/analysis/functional-analysis.md` | Rewritten section by section |
| docs | `docs/dominio/glosario.md`, `docs/arquitectura/fase-2-hexagonal.md`, `docs/arquitectura/img/hexagonal.svg` | Persistence leftovers |

## Tasks

### [x] T1 — A script that finds the drift (~10 min)

- **Layer:** build
- **Files:** `scripts/check-analysis-docs.mjs`, `scripts/check-analysis-docs.test.mjs`, `scripts/README.md`
- **Depends on:** —
- **What to do:**
  1. Test first (`node:test`), with small texts: it reports a class in backticks that exists neither in `src/main` nor in `src/test`, and a rule of the glossary that the functional analysis does not list; it accepts classes of the JDK and of the libraries from a short list with names, not patterns.
  2. The script reads the two analyses (not the front review) and exits with 1 and one line per finding. Without dependencies, like the other scripts.
  3. It is not in the CI yet: the documents fail it until T6.
- **Acceptance criteria:**
  - [x] `node --test "scripts/*.test.mjs"` passes.
  - [x] On today's documents it reports the 22 classes of the technical analysis, the 2 of the functional one and R33-R46.

### [x] T2 — Technical: technologies and framework (sections 1 and 3) (~10 min)

- **Layer:** docs
- **Files:** `docs/analysis/technical-analysis.md`
- **Depends on:** T1
- **What to do:**
  1. Header: the state of `Hexagonal` with its date, instead of «after #103».
  2. Table: Spring Boot 4.2, PostgreSQL and Flyway, the OAuth2 client and resource server, Bootstrap, htmx and Lucide as WebJars, Checkstyle, PMD/CPD and SpotBugs, Schemathesis and oasdiff; Immutables goes away.
  3. Section 3: persistence with JPA (ADR 0019), Jackson with `record`s, the two security chains (web with a session, API with Bearer tokens; Auth0 in production, ADR 0015 and 0024), limits (ADR 0017 and 0018), headers (ADR 0025), web libraries (ADR 0016), languages (ADR 0029) and the scheduled tasks (segment review, outbox relay and its clean-up, revaluation).
- **Acceptance criteria:**
  - [x] Every technology of the table is in `pom.xml`, the CI or the `Dockerfile`, and no direct dependency of `pom.xml` is missing.

### [x] T3 — Technical: architecture, generated code and tests (sections 2, 4, 5 and 6) (~10 min)

- **Layer:** docs
- **Files:** `docs/analysis/technical-analysis.md`
- **Depends on:** T2
- **What to do:**
  1. Section 2: the diagram with today's adapters (`exchangerate`, `telegram`), the input ports per use case (#174) and every output port.
  2. Section 4: Lombok outside the domain and `record` for data (ADR 0009, 0026 and 0028), with one sentence on why Immutables was removed.
  3. Section 5: the rules under their current names, read from `HexagonalArchitectureTests`, `DomainIsolationTests` and `AdapterTestIsolationTests`. The paragraph about `check-domain.mjs` goes away.
  4. Section 6: port contracts run against JPA and against the in-memory doubles, contract tests of the API and test names in camelCase.
- **Acceptance criteria:**
  - [x] Every rule named in section 5 exists in those three classes.

### [x] T4 — Technical: API, delivery, AI and debt (sections 7 to 10) (~10 min)

- **Layer:** docs
- **Files:** `docs/analysis/technical-analysis.md`
- **Depends on:** T3
- **What to do:**
  1. Section 7: errors with codes and translations (ADR 0029), 429 and 503, contract versioning (ADR 0014) and Schemathesis (ADR 0013).
  2. Section 8: today's CI steps, static analysis (ADR 0020), Javadoc (ADR 0036), and Render with Neon and `prod`.
  3. A new short section for observability and security: outbox (ADR 0021), security events and Telegram alerts (ADR 0031), and the threat model (ADR 0030).
  4. Section 9: today's skills (`advance-issues`, `security-watch`, `security-audit` included) and hooks.
  5. Section 10: only debt that is still true; the rest of the detail stays in `pendientes.md`.
- **Acceptance criteria:**
  - [x] The script finds nothing in the technical analysis.
  - [x] Every statement of section 10 has been checked against the code.

### [x] T5 — Functional: actors, areas and model (sections 1 to 4) (~10 min)

- **Layer:** docs
- **Files:** `docs/analysis/functional-analysis.md`
- **Depends on:** T1
- **What to do:**
  1. Header as in T2, and the brand as it is today (monA Bank).
  2. Actors: the visitor signs up through Auth0 in production; the administrator also manages the general ledger.
  3. Areas: currency exchange and the general ledger enter the diagram and get their own subsection; identity explains the realistic mode and the local one.
  4. Model: `CurrencyQuote`, `JournalEntry` and `Revaluation` with their value objects, the events (`CurrencyExchanged` included) with the ledger as a third consumer, and today's domain errors.
- **Acceptance criteria:**
  - [x] Every `DomainException` subclass and every domain event of `domain.model` appears.

### [x] T6 — Functional: use cases, rules, errors and limits (sections 5 to 8) (~10 min)

- **Layer:** docs
- **Files:** `docs/analysis/functional-analysis.md`
- **Depends on:** T5
- **What to do:**
  1. Use cases with their routes, taken from the controllers and `openapi.yaml`: tokens, quotes, converted deposits, ledger, manual entries, reversals and revaluation. One new flow: a foreign-currency deposit from the quote to the journal entry.
  2. The sign-up flow with its unit of work all or nothing (#285), and the variant through Auth0.
  3. Rules R33-R46, summarised in Spanish from the glossary; check R1-R32 against it.
  4. Errors (429, 503, expired session) and the limitations that are still true.
- **Acceptance criteria:**
  - [x] The script finds nothing in either document.
  - [x] Every path of `openapi.yaml` is in the table of use cases.

### [x] T7 — Persistence leftovers in the glossary and the phase-2 design (~10 min)

- **Layer:** docs
- **Files:** `docs/dominio/glosario.md`, `docs/arquitectura/fase-2-hexagonal.md`, `docs/arquitectura/img/hexagonal.svg`
- **Depends on:** —
- **What to do:**
  1. Glossary: the ports name their JPA implementation (`JpaCustomerRepository`, `DatabaseAccountNumberSequence`, `TransactionalUnitOfWork`…), and «Persistence» describes what the database guarantees. The tests cited by the rules do not change.
  2. `fase-2-hexagonal.md`: «Every output adapter is simulated» becomes what each one is today. In the SVG, only the persistence label changes.
- **Acceptance criteria:**
  - [x] `InMemory` only appears in the glossary as the name of a test that proves a rule.
  - [x] The SVG has been looked at rendered.

### [x] T8 — Check in the CI and project status (~5 min)

- **Layer:** build, docs
- **Files:** `.github/workflows/ci.yml`, `docs/ia/estado-del-proyecto.md`, `decisiones.md`, `pendientes.md`, `historial.md`
- **Depends on:** T4, T6, T7
- **What to do:**
  1. A step after the other script checks: `node scripts/check-analysis-docs.mjs`.
  2. `pendientes.md`: the note «Not yet up to date» of #150 goes away. `decisiones.md`: what the check covers and what it does not.
- **Acceptance criteria:**
  - [x] With a made-up class in one document, or without R46, the script fails; restored, it passes.

### [x] T9 — Corrections from the review (~10 min)

- **Layer:** docs, build
- **What was done:** 18 imprecise statements corrected (units of work per use case, consumers, web errors, limits, exceptions of the input adapters…), and the script now sees names that start with an acronym or carry their package, and no longer takes a string with `/*` for a comment.
- **Acceptance criteria:**
  - [x] The two script failures have a test that failed first.

## Global acceptance criteria

**Specific:**

- [x] Neither analysis states anything false that the issue lists.
- [x] Links between documents work.
- [x] `git diff origin/Hexagonal... -- src pom.xml` is empty.

**Fixed:**

- [x] All tasks and their criteria are checked.
- [x] `./mvnw verify` ends in `BUILD SUCCESS` (JUnit + ArchUnit + static analysis).
- [x] `./mvnw spring-boot:run` starts and `GET /actuator/health` returns `{"status":"UP"}`.
- [x] The phase architecture is respected (hexagonal: dependencies point to the hexagon), verified by ArchUnit.
- [x] The domain only depends on the JDK (rule D1, which also rejects Lombok; ADR 0009 and 0026), verified by ArchUnit.
- [x] New tests follow `src/test/CLAUDE.md`: n/a (only `node:test`).
- [x] No dependencies added beyond the planned ones (or justified in an ADR).
- [x] If the API changes: n/a.
- [x] Every new user-facing text has its key in `i18n/`: n/a.
- [x] Public and protected production code has its Javadoc in Spanish: n/a.
- [x] If it touches security, the threat model is updated: n/a (it only describes what exists).
- [x] Any new business term is in `docs/dominio/glosario.md`.
- [x] Documentation written or changed by this plan is in English, except `docs/analysis/` (Spanish, `CLAUDE.md`).
- [x] Project status updated: issue status and next step in `docs/ia/estado-del-proyecto.md` (kept short), new decisions in `decisiones.md`, pending items in `pendientes.md` and a row in `historial.md`.

## Risks and open questions

- **Question: do we keep the check in the CI (T1 and T8)?** Recommended: yes. These documents went stale because nothing warned about it. The cost: whoever renames a class cited there, or adds a rule, must also touch the analysis in that PR. Without it, T1 and the CI step go away and the same search is run once by hand (~15 min less).
- **What the check does not see:** a new technology that nobody mentions, or a sentence that stops being true without naming a class. Those still depend on the review.
- **Documents of this size can bring new mistakes.** Each statement is taken from the code or an ADR, not from memory, and the `revisor-ddd` review is asked to look for false statements.
