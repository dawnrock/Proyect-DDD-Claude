# Plan: No script injection in the CI workflows

- **Issue:** [#244](https://github.com/dawnrock/Proyect-DDD-Claude/issues/244)
- **Type:** fix
- **Phase:** 2 · Hexagonal architecture
- **Base branch:** `Hexagonal`
- **Date:** 2026-12-02
- **Status:** done
- **Total estimate:** ~30 min (4 tasks)

## Goal

Close the open threat **S8** of the threat model (#231, OWASP A08).

- **Current behaviour:** the «Aviso por Telegram si falla» step of `.github/workflows/ci.yml` writes `${{ github.repository }}`, `${{ github.ref_name }}`, `${{ github.server_url }}` and `${{ github.run_id }}` **inside its `run:` script**, in a step that holds `TELEGRAM_BOT_TOKEN` and `TELEGRAM_CHAT_ID`. GitHub replaces the expressions before the shell reads the script, so a branch name with shell metacharacters (`a";curl…;"`) would run as code.
- **Expected behaviour:** no `run:` contains a `${{ }}` expression. The values reach the script as environment variables, quoted. A guard in the CI keeps it that way.

### Out of scope

- `with:` inputs (`claude-code-review.yml`'s `prompt`, the `secrets.*` tokens): they are not shell scripts. Its `${{ github.repository }}` and PR number are not attacker-controlled text anyway.
- `if:` conditions (`claude.yml` reads comment bodies with `contains()`): expressions there are evaluated by GitHub, not by a shell.
- `env:` values with expressions (`PR_BODY`, `BASE_REF`): that is the safe pattern this plan moves to.

## Context

Review of the four workflows (`ci.yml`, `claude.yml`, `claude-code-review.yml`, `htmx-latest-check.yml`): the Telegram step is the **only** `run:` with `${{ }}`. Every other script already reads its values from `env:` (`PR_BODY`, `BASE_REF`, `ISSUE`, `GH_TOKEN`) or from GitHub's default variables (`$GITHUB_REPOSITORY`).

| Layer / package | File | Change |
| --------------- | ---- | ------ |
| build | `scripts/check-workflow-expressions.mjs` (new) + `.test.mjs` | Guard: fails if a `run:` (inline or block scalar) contains `${{`. |
| build | `.github/workflows/ci.yml` | Telegram step with `$GITHUB_REPOSITORY`, `$GITHUB_REF_NAME`, `$GITHUB_SERVER_URL`, `$GITHUB_RUN_ID` between double quotes; a step that runs the guard. |
| docs | `scripts/README.md`, `docs/arquitectura/threat-model.md`, `docs/ia/*.md` | S8 → covered. |

Technical decisions:

- **GitHub's default variables, not a new `env:` block.** `GITHUB_REPOSITORY`, `GITHUB_REF_NAME`, `GITHUB_SERVER_URL` and `GITHUB_RUN_ID` are already in every step's environment, with the same values as the expressions. Inside double quotes the shell expands them as plain text: a `;` or `$(…)` in a branch name stays text. This is what the issue asks (no `${{ }}` in `run:`), with less YAML.
- **The guard forbids every `${{` in a `run:`**, not only the dangerous contexts. A list of «dangerous» contexts (`head_ref`, `ref_name`, `event.*.body`, `title`…) is easy to get wrong; «everything goes through `env:`» is one rule anyone can follow, and today's workflows already meet it after T1.
- **Same shape as `check-pinned-actions.mjs` (#230):** a line-by-line reader without dependencies, an exported pure function with `node:test` tests, a `main` that lists file and line. It reads `run:`, `- run:` and quoted keys, inline values and block scalars (`|`, `>`, with indicators like `|-`), which end at the first non-empty line indented no deeper than the key. Like #230, a false positive is acceptable, never a false green.
- **The guard runs in the `verify` job**, next to «Acciones fijadas por SHA», and its tests run with the other `scripts/*.test.mjs`.

## Tasks

### [x] T1 — Reproduce with the guard: no expression inside a `run:` (~10 min)

- **Layer:** build
- **Files:** `scripts/check-workflow-expressions.mjs`, `scripts/check-workflow-expressions.test.mjs`
- **Depends on:** —
- **What to do:**
  1. Tests first (`node --test`), on `findExpressionsInRun(text, file)`:
     - an inline `run: echo ${{ github.ref_name }}` is reported with its line;
     - a block scalar (`run: |`, `run: >`, `run: >-`) with `${{` in its second line is reported with that line;
     - `- run:` and `"run":` are read too;
     - `${{` in `env:`, `with:` or `if:` is **not** reported, nor in a line after the block ends;
     - a commented-out line (`# run: … ${{ }}`) is not reported.
  2. Implement the function and `main` (default directory `.github/workflows`, exit 1 listing `file:line`), with the `realpathSync` entry check of `check-pinned-actions.mjs`.
  3. Run it on the real workflows: it reports the Telegram step of `ci.yml` (red), which reproduces S8.
- **Note:** a test caught that the block's indentation must be the column of the `run` key itself, not of the line: in `- run: |`, the sibling `env:` is at the key's column and ends the script.
- **Acceptance criteria:**
  - [x] The tests pass, and they were red before the implementation.
  - [x] `node scripts/check-workflow-expressions.mjs` fails today and names `ci.yml` and the Telegram line.

### [x] T2 — Fix the Telegram step and run the guard in the CI (~5 min)

- **Layer:** build
- **Files:** `.github/workflows/ci.yml`
- **Depends on:** T1
- **What to do:**
  1. Rewrite the message of the Telegram step with `"$GITHUB_REPOSITORY"`, `"$GITHUB_REF_NAME"`, `"$GITHUB_SERVER_URL"` and `"$GITHUB_RUN_ID"` inside the double-quoted argument, with a comment citing #244.
  2. Add the step «Sin expresiones en los scripts (OWASP A08)» (`node scripts/check-workflow-expressions.mjs`) after «Acciones fijadas por SHA».
  3. Check that the message is the same: run the new `run:` line locally with those variables set and a branch name with `;` and `$(…)`, and see it printed literally (with `notify.mjs` replaced by `echo`).
- **Acceptance criteria:**
  - [x] `node scripts/check-workflow-expressions.mjs` passes; `node scripts/check-pinned-actions.mjs` still passes.
  - [x] The local check prints the hostile branch name as text, without running it.

### [x] T3 — Docs, threat model and project status (~10 min)

- **Layer:** docs
- **Files:** `scripts/README.md`, `docs/arquitectura/threat-model.md`, `docs/ia/pendientes.md`, `decisiones.md`, `estado-del-proyecto.md`, `historial.md`
- **Depends on:** T2
- **What to do:**
  1. `scripts/README.md`: a section for `check-workflow-expressions.mjs`, like the one of `check-pinned-actions.mjs`. The file is written in Spanish, like the rest of `scripts/README.md`.
  2. Threat model (step 6.3 of `implement-plan`): S8 becomes **covered** (default variables, the guard). Remove it from «Open threats» and update «Last reviewed».
  3. `pendientes.md`: remove the S8 entry. `decisiones.md`: the rule (no `${{ }}` in `run:`; values through `env:` or GitHub's default variables). Update the status and add the history row.
- **Acceptance criteria:**
  - [x] The model says S8 is covered, and the only open threat is W10/P7 (#232).
  - [x] Status, decisions, pending items and history are updated.

### [x] T4 — Review fixes (~5 min)

- **Layer:** build · docs
- **Files:** `scripts/check-workflow-expressions.test.mjs`, `scripts/README.md`, `docs/ia/pendientes.md`
- **Depends on:** T3
- **What to do:** fix the findings of the `revisor-ddd` review (no blockers).
  1. **Tests for forms the logic reads but no test fixed:** the value on the next line, the flow form `{ run: … }`, a blank line and a comment inside the block, and `defaults: run:` (without an expression: accepted; with `working-directory: ${{ … }}`: reported, an accepted false positive).
  2. **Limits of the guard, documented** in `scripts/README.md` and `pendientes.md`: a `with:` that is code (`actions/github-script`'s `script:`) and composite actions in `.github/actions/` are not checked. Neither exists today.
- **Acceptance criteria:**
  - [x] The 16 tests pass. They passed on the first run (characterization), so they were sabotaged: without the blank-line rule, the block test fails.
  - [x] The limits are in the README and in `pendientes.md`.

## Global acceptance criteria

**Specific:**

- [x] No `run:` of `.github/workflows/` uses `${{ github.ref_name }}`, `${{ github.head_ref }}` or issue or PR text directly; in fact none uses any `${{ }}`, and the CI checks it.
- [x] The Telegram notice keeps the same text.
- [x] The threat model (S8 → covered) and `pendientes.md` are updated.

**Fixed:**

- [x] All tasks and their criteria are checked.
- [x] `./mvnw verify` ends in `BUILD SUCCESS` (JUnit + ArchUnit).
- [x] `./mvnw spring-boot:run` starts and `GET /actuator/health` returns `{"status":"UP"}`.
- [x] The phase architecture is respected (hexagonal: dependencies point to the hexagon), verified by ArchUnit (n/a: no Java change).
- [x] The domain only depends on the JDK (rule D1, which also rejects Lombok; ADR 0009 and 0026), verified by ArchUnit.
- [x] New tests follow `src/test/CLAUDE.md` (n/a: the new tests are `node:test`, named like those of `check-pinned-actions.test.mjs`).
- [x] No dependencies added beyond the planned ones (or justified in an ADR).
- [x] If the API changes: … (n/a: no API change).
- [x] Any new business term is in `docs/dominio/glosario.md` (n/a).
- [x] Documentation written or changed by this plan is in English.
- [x] Project status updated: issue status and next step in `docs/ia/estado-del-proyecto.md` (kept short), new decisions in `decisiones.md`, pending items in `pendientes.md` and a row in `historial.md`.

## Risks and open questions

- **The Telegram step only runs on failure**, so the PR's CI will not exercise it. T2's local check covers the message; the first real failure on a phase branch will confirm it.
- **The guard is stricter than the threat:** a harmless `${{ secrets.X }}` or `${{ github.run_id }}` in a `run:` will also fail. That is on purpose (one simple rule); the message says to move the value to `env:`.
- **Scope:** the issue asks to fix and review the workflows; the guard is an addition, in the spirit of #230, so the review does not have to be repeated by hand. Kept by the user's decision on 2026-12-04.
