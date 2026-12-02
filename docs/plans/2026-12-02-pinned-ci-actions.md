# Plan: CI actions pinned by commit SHA

- **Issue:** [#230](https://github.com/dawnrock/Proyect-DDD-Claude/issues/230)
- **Type:** refactor (build)
- **Phase:** 2 · Hexagonal architecture
- **Base branch:** `Hexagonal`
- **Date:** 2026-12-02
- **Status:** done
- **Total estimate:** ~45 min (5 tasks, T5 from the review)

## Goal

Close OWASP A08 (software and data integrity failures) for the CI. Every `uses:` in `.github/workflows/` is pinned today by a movable tag, such as `actions/checkout@v7` or `anthropics/claude-code-action@v1`. If an action's repository were compromised, the next CI run would execute its code with our secrets.

After this issue:
- every action is pinned by its full 40-character commit SHA, with the version in a comment (`uses: actions/checkout@<sha> # v7.0.1`), the format Dependabot updates;
- a guard in the CI fails if any `uses:` is not pinned.

What must **not** change: what each workflow does, its triggers, permissions and steps.

### Out of scope

- An SBOM or a signed jar. Both would need a new plugin (ADR) and are assessed separately (issue scope).
- Tools installed by version inside `run:` steps (`@redocly/cli@2.71.0`, `oasdiff@v1.35.0`, `schemathesis==4.33.4`). They are already pinned by an exact version and are not `uses:` (`pendientes.md`, #204).
- Changing the major version of any action.

## Context

| Layer / package | File | Change |
| --------------- | ---- | ------ |
| build | `scripts/check-pinned-actions.mjs` (new) + `scripts/check-pinned-actions.test.mjs` | The guard: lists every `uses:` that is not pinned by SHA; exit 1 if any. |
| build | `.github/workflows/ci.yml` | 7 `uses:` pinned, plus a new step that runs the guard. |
| build | `.github/workflows/claude.yml`, `claude-code-review.yml` | 2 `uses:` each, pinned. |
| build | `.github/workflows/htmx-latest-check.yml` | No `uses:` (only `run:`): nothing to pin, but the guard scans it. |
| build | `.github/dependabot.yml` | Comment only: the `github-actions` entry keeps SHA and comment up to date. |
| docs | `scripts/README.md`, `docs/ia/*.md` | The guard, the decision, the follow-up check of Dependabot. |

Actions in use today:
- `actions/checkout@v7` (3×), `actions/dependency-review-action@v5`;
- `actions/setup-java@v6`, `setup-node@v7`, `setup-python@v7`, `setup-go@v7`;
- `anthropics/claude-code-action@v1` (2×).

Technical decisions:

- **Which commit:** the commit of the **latest release tag of the same major** the workflow uses today, for example `v7` → `v7.0.1`. It is resolved with `git ls-remote --tags https://github.com/<owner>/<repo>`. For an annotated tag, the peeled `^{}` line gives the commit, not the tag object. The comment carries that exact version, and the SHA is checked against the comment again before committing.
- **Guard rules.** A `uses:` value is valid if it is one of:
  - `owner/repo[/path]@<40 hex>`;
  - a local action `./…`;
  - `docker://…@sha256:<64 hex>`.

  Anything else fails, with file, line and value: a tag, a branch, a short SHA, or a `docker://` reference by tag. The guard reads every `*.yml`/`*.yaml` in `.github/workflows/`, line by line with a regular expression. It needs no YAML library, so there is no new dependency (ADR 0020 spirit, issue requirement).
- **The version comment is required.** The guard also fails when a pinned `uses:` lacks a `# v…` comment. Without it, Dependabot cannot show which version a SHA is, and a reviewer cannot check it either.
- **Where it runs:** a step of the `verify` job of `ci.yml`, next to the other script checks, on every push and PR. Its unit tests run with the existing `node --test "scripts/*.test.mjs"` step.
- **Dependabot (#204):** its `github-actions` ecosystem updates `@<sha> # vX.Y.Z` pins in place, both the SHA and the comment. This can only be confirmed by its next weekly run, on Monday. So the plan records an owner/Claude check in `pendientes.md` instead of claiming it.

## Tasks

### [x] T1 — Guard script with its tests (~10 min)

- **Layer:** build
- **Files:** `scripts/check-pinned-actions.mjs`, `scripts/check-pinned-actions.test.mjs`
- **Depends on:** —
- **What to do:**
  1. Tests first (`node:test`, like `check-contract-version.test.mjs`) on an exported `findUnpinned(text, file)` function. These cases are accepted:
     - a 40-hex SHA with a `# v7.0.1` comment;
     - a local `./action`;
     - `docker://…@sha256:…`.

     These are rejected:
     - a tag (`@v7`);
     - a branch (`@main`);
     - a short SHA;
     - a SHA without a version comment;
     - `docker://alpine:3`.

     Both forms are covered: `- uses:` and `uses:` under `name:`, with or without quotes.
  2. The CLI form reads `.github/workflows/*.y{a,}ml` (or the directory given as argument) and prints each offence as `file:line value`. It exits with 1 if there is any.
- **Acceptance criteria:**
  - [x] `node --test scripts/check-pinned-actions.test.mjs` passes.
  - [x] `node scripts/check-pinned-actions.mjs` **fails** on the current workflows and lists the 11 `uses:` (red before T2).

### [x] T2 — Pin every action by SHA (~10 min)

- **Layer:** build
- **Files:** `.github/workflows/ci.yml`, `claude.yml`, `claude-code-review.yml`
- **Depends on:** T1
- **What to do:**
  1. For each action, resolve the latest tag of its current major, and its commit, with `git ls-remote --tags`.
  2. Replace `@vN` with `@<sha> # vN.x.y`.
  3. Re-check each SHA against its comment (`git ls-remote … refs/tags/vN.x.y` gives the same SHA).
- **Acceptance criteria:**
  - [x] `node scripts/check-pinned-actions.mjs` passes. No action goes by tag, and each SHA matches the version in its comment.
  - [x] `git diff` only changes `uses:` lines.
- **Result:**
  - Pinned versions:
    - `checkout` v7.0.1;
    - `dependency-review-action` v5.0.1;
    - `setup-java` v6.3.0;
    - `setup-node` v7.2.0;
    - `setup-python` v7.1.0;
    - `setup-go` v7.1.0;
    - `claude-code-action` v1.0.292.
  - Every floating major tag pointed to that same commit, so the CI runs the same code as before.
  - `dependency-review-action@v5` was a **branch**, not a tag: the repository has no `v5` tag. It moved with every commit to that branch. Its head was `v5.0.1`.

### [x] T3 — The guard in the CI (~5 min)

- **Layer:** build
- **Files:** `.github/workflows/ci.yml`
- **Depends on:** T2
- **What to do:**
  1. Add the step «Acciones fijadas por SHA (OWASP A08)» to the `verify` job, right after the script tests: `node scripts/check-pinned-actions.mjs`.
  2. Sabotage locally: put `@v7` back on one line, see the guard fail with file and line, then revert.
- **Acceptance criteria:**
  - [x] The guard fails with a `uses:` by tag (red) and passes with all of them pinned (green). Sabotage: `actions/checkout@v7` on line 20 of `ci.yml` gave `ci.yml:20 actions/checkout@v7` and exit 1; reverted, all four workflows passed.
  - [ ] The PR's `verify` job runs the new step green. The CI only runs on pull requests (`on: pull_request` / push to the phase branches), so this is checked on the PR itself.

### [x] T4 — Docs and project status (~10 min)

- **Layer:** docs
- **Files:** `scripts/README.md`, `.github/dependabot.yml` (comment), `docs/ia/decisiones.md`, `pendientes.md`, `estado-del-proyecto.md`, `historial.md`
- **Depends on:** T3
- **What to do:**
  1. In `scripts/README.md`, add a section for `check-pinned-actions.mjs`: what it accepts, how to run it, how to pin a new action.
  2. In the comment of `dependabot.yml`, note that `github-actions` keeps SHA and version comment up to date.
  3. In `decisiones.md`, record that actions are pinned by full SHA with a version comment, that the guard enforces it, and how to add an action.
  4. In `pendientes.md`:
     - check that Dependabot's first `github-actions` PR after the merge updates SHA and comment;
     - if it does not, record it there.
  5. Update `estado-del-proyecto.md` (#230 done, next #231) and add the row in `historial.md`.
- **Acceptance criteria:**
  - [x] The decision is documented, and the status, history and pending items are updated.

### [x] T5 — Review fixes (~10 min)

- **Layer:** build
- **Files:** `scripts/check-pinned-actions.mjs`, `scripts/check-pinned-actions.test.mjs`
- **Depends on:** T4
- **What to do:** fix the two important findings of the `revisor-ddd` review.
  1. **Forms that skipped the guard.** It only recognised `uses:` at the start of a line or after `- `, so these valid YAML forms passed unchecked:
     - the flow form `- { name: x, uses: … }`;
     - a quoted key `"uses":`;
     - a value on the next line.

     It now finds the `uses` key in any of them, and reads the value from the next line when needed. A line inside a `run: |` block that looks like a `uses:` is still checked: a false positive is possible, a false green is not.
  2. **False green.** Run through a symbolic link, the `import.meta.url === argv[1]` comparison failed, so `main()` never ran and the script exited 0. It now compares with `realpathSync(argv[1])`, and importing the module (with no `argv[1]`) does not run the check.
  3. **Tests for the cases the review listed:** CRLF, an upper-case SHA, a reusable workflow by tag, a comment that is not a version, `docker://` without a digest, the symbolic link and the plain import.
- **Acceptance criteria:**
  - [x] The new tests failed first (7 failures, as expected) and pass now. 25 tests in the file, 42 across `scripts/`.
  - [x] `node scripts/check-pinned-actions.mjs` passes on the four workflows.

## Global acceptance criteria

**Specific:**

- [x] No action in `.github/workflows/` goes by tag; each SHA matches the version in its comment.
- [x] The guard fails with a `uses:` by tag (shown red) and passes green with every action pinned.
- [ ] The CI runs green with the pinned actions: `verify`, `dependency-review` and `claude-review` on the PR itself (checked on the PR before merging).

**Fixed:**

- [x] All tasks and their criteria are checked, except the T3 one that only the PR's CI can show.
- [x] `./mvnw verify` ends in `BUILD SUCCESS` (JUnit + ArchUnit).
- [x] `./mvnw spring-boot:run` starts and `GET /actuator/health` returns `{"status":"UP"}`.
- [x] The phase architecture is respected (hexagonal: dependencies point to the hexagon), verified by ArchUnit (no Java change).
- [x] The domain only depends on the JDK (rule D1, which also rejects Lombok; ADR 0009 and 0026), verified by ArchUnit.
- [x] New tests follow `src/test/CLAUDE.md` (n/a for JUnit: the new tests are `node:test`, with their names in Spanish like the existing script tests).
- [x] No dependencies added beyond the planned ones (or justified in an ADR): the guard uses only Node.
- [x] If the API changes: … (n/a: the API does not change).
- [x] Any new business term is in `docs/dominio/glosario.md` (n/a).
- [x] Documentation written or changed by this plan is in English (`scripts/README.md` stays in Spanish like the rest of that file).
- [x] Project status updated: issue status and next step in `docs/ia/estado-del-proyecto.md` (kept short), new decisions in `decisiones.md`, pending items in `pendientes.md` and a row in `historial.md`.

## Risks and open questions

- **`claude-code-action` moves fast.** Pinned, it no longer picks up fixes by itself. Dependabot proposes them weekly, grouped, and its PRs are merged only with the user's «yes» (#204).
- **A workflow edited by hand** with a new `uses:` by tag will fail the CI on that same PR. That is intended, and `scripts/README.md` explains how to pin it.
- **Dependabot cannot be checked in this PR.** Its next run comes after the merge, so the check stays in `pendientes.md` until its first `github-actions` PR.
