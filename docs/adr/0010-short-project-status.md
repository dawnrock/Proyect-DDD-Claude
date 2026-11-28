# 0010 · A short project status, with annexes

- **Status:** accepted · 2026-10-30
- **Issue:** #57

## Context

The goal of #57 was to spend fewer tokens in every Claude Code session, above all ahead of phase 2, where the move to hexagonal touches every package.

A session never loads the whole project. What every new session reads is `CLAUDE.md` (~1.6k tokens) and, because `CLAUDE.md` asks for it, `docs/ia/estado-del-proyecto.md`, which had grown to 13.3 KB (~3.5k tokens): where we are, the next step, the working agreements, and also every past decision, pending item and PR. Code (~95k tokens) and `docs/` (~85k tokens) are only read on demand. The project status is therefore the one document whose size every session pays for.

## Decision

- `docs/ia/estado-del-proyecto.md`, which every session reads, keeps only where we are, the next step and the working agreements (13.3 KB → 2.9 KB).
- Decisions, pending items and history move to `docs/ia/decisiones.md`, `pendientes.md` and `historial.md`, which are read only when a task needs them.
- Every PR that closes an issue updates the status and its annexes; `scripts/check-project-status.mjs` checks it in the CI.

## Alternatives

- **One long status file:** simpler, but every session pays for the whole history.
- **No status file, only the issues:** the sessions would have to rebuild the context from GitHub each time.

## Consequences

- Every new session reads ~2.5k-3k fewer tokens of project status.
- The annexes grow freely; the status has to be kept short by hand ("kept short on purpose").
