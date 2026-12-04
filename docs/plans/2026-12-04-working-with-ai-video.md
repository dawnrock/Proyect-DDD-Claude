# Plan: Video 4 · How I work with AI, from the issue to production

- **Issue:** [#193](https://github.com/dawnrock/Proyect-DDD-Claude/issues/193) (part of [#189](https://github.com/dawnrock/Proyect-DDD-Claude/issues/189))
- **Type:** feature
- **Phase:** 2 · Hexagonal architecture
- **Base branch:** `Hexagonal`
- **Date:** 2026-12-04
- **Status:** in progress
- **Total estimate:** ~80 min (5 tasks), in two parts

## Goal

A video of about 75 s, `portfolio/video/trabajo-con-ia/`, on the repository's Claude Code workflow with real evidence: issue → plan → TDD with one commit per task → PR against the phase branch → CI → merge → Render, the AI pieces (skills, agents, hooks, the short project status) and a real end-to-end example. Same series rules. **Two parts** (the user's decision of 2026-12-04): the script, scenes and a draft now; the HeyGen voice and the final render in January; this PR says «Refs #193».

## Context

Facts checked in the repository (internal):

| Claim | Evidence |
| ----- | -------- |
| Skills `plan-feature`, `implement-plan`, `implement-plan-team`, `advance-issues` (and others) | `.claude/skills/` (7 skills) |
| Agents `revisor-ddd`, `buscador-referencias`, `backend-dev`, `web-dev` | `.claude/agents/` |
| Hooks | `.claude/settings.json` (`hooks`) |
| The plan is published on the issue; one commit per task; TDD | `plan-feature` and `implement-plan` skills; any recent plan in `docs/plans/` |
| The Auth0 series: four issues, two of them by the back/web team on a frozen contract | `docs/ia/historial.md` (#196 → PR #200 and #198 → PR #202), `docs/contracts/auth0-web-login.md`, `auth0-sign-up.md` |
| CI: tests, ArchUnit, static analysis with Find Security Bugs, Schemathesis, dependency review, the project-status check, Claude's review, a Telegram notice when it fails | `.github/workflows/ci.yml`, `claude-code-review.yml` |
| Security inside the cycle: actions pinned by SHA, threat model updated by every security PR | #230 (PR #240), ADR 0030 |
| The project status for the next session | `docs/ia/estado-del-proyecto.md` and its annexes |

## Tasks

### [ ] T1 — Storyboard (~15 min)

- **Acceptance criteria:**
  - [ ] Every claim from the table; no secrets or personal data on screen (issue criterion).

### [ ] T2 — Scenes (~35 min)

- **Acceptance criteria:**
  - [ ] `hyperframes check` without errors; key frames reviewed with snapshots.

### [ ] T3 — Draft with the draft voice (~10 min)

- **Acceptance criteria:**
  - [ ] Draft MP4 1920×1080 shared with the user.

### [ ] T4 — Docs of part 1 (~5 min)

- **Acceptance criteria:**
  - [ ] `docs/ia/*` updated; the PR says «Refs #193».

### [ ] T5 — Part 2 (January): HeyGen voice and final render; the video's README with links to the evidence (issue criterion)

## Global acceptance criteria

**Specific:**

- [ ] Composition in `portfolio/video/trabajo-con-ia/`, rendered to an MP4 1920×1080 (final in part 2).
- [ ] Example and figures checkable in the repository (links in the video's README, part 2).
- [ ] No secrets or personal data on screen.
- [ ] monA Bank brand; reviewed by the user.

**Fixed:**

- [ ] All tasks and their criteria are checked (T5 in part 2).
- [ ] `./mvnw verify` ends in `BUILD SUCCESS` (JUnit + ArchUnit).
- [ ] `./mvnw spring-boot:run` starts and `GET /actuator/health` returns `{"status":"UP"}`.
- [ ] The phase architecture is respected: n/a (no Java changes).
- [ ] The domain only depends on the JDK: n/a.
- [ ] New tests follow `src/test/CLAUDE.md`: n/a.
- [ ] No dependencies added beyond the planned ones (or justified in an ADR).
- [ ] If the API changes: n/a.
- [ ] Any new business term is in `docs/dominio/glosario.md`: n/a.
- [ ] Documentation written or changed by this plan is in English (the video's working documents are in Spanish).
- [ ] Project status updated: `estado-del-proyecto.md`, `decisiones.md`, `pendientes.md` and a row in `historial.md`.

## Risks and open questions

- **Decided by the user (2026-12-04):** everything now, voice in January.
