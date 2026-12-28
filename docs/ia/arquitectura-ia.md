# AI architecture of the project

How this repository applies what was learned in the *Claude Code for software development* course. It adapts the architecture of [curso-claude](https://github.com/dawnrock/curso-claude) (Node/Express/Angular) to a Java 21 + Spring Boot project with DDD.

## Map of the pieces

```mermaid
flowchart LR
    I[GitHub issue<br/>phase milestone] -->|/plan-feature N| P[docs/plans/*.md<br/>+ comment on the issue]
    P -->|/implement-plan N| W[git worktree<br/>TDD per task]
    W -->|/commit| C[1 commit per task]
    W -->|revisor-ddd| R[DDD review]
    C --> PR[PR against Monolithic / Hexagonal]
    PR --> CI[CI: mvnw verify]
    PR --> CR[Claude Code Review]
    CI -. on failure .-> T[(Telegram)]
```

| Piece | File | Course chapter | Purpose |
| ----- | ---- | -------------- | ------- |
| Global context | `CLAUDE.md` | 6.2, 7.2 | Stack, commands, architecture per phase, conventions and restrictions. Short; the details are indexed in `docs/` without `@`. |
| Folder context | `src/test/CLAUDE.md` | 7.2.3 | JUnit and ArchUnit conventions; only loaded when working on tests. |
| Mandatory rules | `.claude/settings.json` (`permissions`) | 7.2.4 | `allow` for safe commands (`./mvnw`, read-only `git`); `deny` for `.env`, the token, editing the hooks (`Edit`) and `git push --force`/`master`. |
| Command | `.claude/commands/commit.md` | 8.4 | Conventional Commits in Spanish; refuses to commit on `master`. |
| Skill | `.claude/skills/plan-feature/` | 9, 9.2.3 | Issue → plan with 5-10 min tasks and criteria, following `assets/template.md`. |
| Skill | `.claude/skills/implement-plan/` | 9, 13.1 | Plan → worktree → TDD → commits → PR against the phase branch. In cloud sessions, where the environment imposes a development branch (`claude/*`), it works on that branch without a worktree and opens the PR from it (step 2 bis, #136). `references/gh-en-la-nube.md` holds the `gh api` equivalents of `gh issue` and `gh pr`, which cloud sessions refuse. |
| Skill | `.claude/skills/advance-issues/` | 9 | Autonomous loop over the open issues (2026-11-17): picks the most coherent order (blockers and dependencies first), then `plan-feature` → `implement-plan`/`implement-plan-team` → merge with green checks, without waiting for approval between steps; it only stops to ask the user for a concrete decision (`AskUserQuestion` with options). |
| Skill with supporting material | `.claude/skills/ddd-building-block/` | 9.2 | `references/` (DDD rules, Lombok and records), `templates/` (VO, entity, test). The domain rules are checked by ArchUnit in `./mvnw verify` (ADR 0026). |
| Phase 2 skill | `.claude/skills/hexagonal-adapter/` | 9.2 | Templates for port, adapter and adapter test. |
| Third-party skill | `.claude/skills/security-audit/` | 9 | Cloudflare's `security-audit` (copied from `cloudflare/security-audit-skill`, commit `c1c8a8c`, with its licence; #140, #141). Guidance mode for focused security questions; full audit mode (six phases with isolated agents, reports outside the repository) only on an explicit request. When to use it: see Security. |
| Skill | `.claude/skills/security-watch/` + `scripts/security-watch.mjs` | 9, 9.2.2, 14 | Security watch: the script collects the known vulnerabilities of every dependency (OSV) and the OWASP changes that apply; the skill studies whether they affect the code and, only if they do, opens an issue with its plan (`plan-feature`). It never implements. A monthly Claude Code scheduled task runs it. |
| Subagent | `.claude/agents/revisor-ddd.md` | 10.2 | DDD and architecture review, without edit rights, with Sonnet. |
| Subagent | `.claude/agents/buscador-referencias.md` | 10.1, 10.3 | Wide searches with Haiku so the main context does not fill up: Grep/Glob, plus the `LSP` tool for references, definitions and implementations of Java symbols (ADR 0027). |
| Plugin | `jdtls-lsp` (`enabledPlugins` in `.claude/settings.json`) | 10.3 | Java language server (Eclipse JDT.LS) behind the `LSP` tool; needs `jdtls` on the `PATH`, otherwise searches fall back to Grep (ADR 0027). |
| Teammates | `.claude/agents/backend-dev.md`, `.claude/agents/web-dev.md` | 10.2, 13.2 | One agent per side (back / web), with limited tools and packages; they review and negotiate the contract. `web-dev` checks the `modern-web-guidance` plugin skill before writing templates, CSS or JavaScript. `backend-dev` has the read-only tools of the Neon plugin (MCP) to check the production schema and logs (ADR 0019; user decision, 2026-11-23). |
| Team skill | `.claude/skills/implement-plan-team/` | 13.1, 13.2 | Back + web issue: contract first (`docs/contracts/`), parallel implementation in worktrees, integration and one PR (ADR 0007). |
| `PreToolUse` hook | `.claude/hooks/block-backlog-json.mjs` | 12 | Blocks reading the backlog seed: the issues are the source of truth. |
| `PostToolUse` hook (Bash) | `scripts/clean-merged-worktrees.mjs --hook` | 12 | After a `gh pr merge`, deletes the teammates' worktrees (`.claude/worktrees/agent-*`) that are merged and clean, and every merged local branch not in use (except the phase branches, `master` and `claude/*`). It complements, not contradicts, the agreement to delete every branch and worktree of a PR once merged (`implement-plan`, step 8): the skill also removes the remote branch after checking it is contained in the base branch, and resets a session's imposed `claude/*` branch to the updated base instead of deleting it (#136). |
| Deterministic scripts | `scripts/seed-issues.mjs`, `scripts/notify.mjs` | 9.2.2, 14 | Create the backlog; send notifications. |
| Memory between sessions | `docs/ia/estado-del-proyecto.md` + annexes `decisiones.md`, `pendientes.md`, `historial.md` + `scripts/check-project-status.mjs` | 6.2, 12, 14 | Entry point of every session (cited by `CLAUDE.md`), short on purpose; the annexes are only read when needed (ADR 0010). Updated by `implement-plan` / `implement-plan-team`, required by the plan template, checked by `revisor-ddd`, and CI fails if a PR that closes an issue does not touch it. |
| CI/CD | `.github/workflows/ci.yml` | 14 | The deterministic part (build, tests, ArchUnit, domain rules, project status, OpenAPI lint and, since #107, the contract tests with Schemathesis against the running jar, ADR 0013; since #112, on pull requests, the contract version check with oasdiff, ADR 0014; since #168, static analysis with Checkstyle, PMD/CPD and SpotBugs inside `mvnw verify`, ADR 0020) without AI. |
| CI/CD with AI | `.github/workflows/claude.yml`, `claude-code-review.yml` | 14 | `@claude` on issues/PRs and an automatic Opus review of every commit of a PR (#287): `claude-review` reviews with a read-only token and returns data; `claude-review-result` (`scripts/publish-claude-review.mjs`) publishes it as a comment and is red without a review. |
| Agent teams | `env.CLAUDE_CODE_EXPERIMENTAL_AGENT_TEAMS` | 13.2 | Enabled for research or review tasks in parallel. |

## Back + web features as a team (chapter 13)

```mermaid
sequenceDiagram
    participant L as Lead (implement-plan-team)
    participant B as backend-dev
    participant W as web-dev
    L->>L: T0 · draft of docs/contracts/slug.md + types without logic
    L->>B: reviews the contract
    L->>W: reviews the contract
    B-->>W: proposals / agreement
    W-->>B: proposals / agreement
    L->>L: commit "agrees the contract" (frozen)
    par in parallel, each in its own worktree
        B->>B: domain → application → persistence → REST (TDD)
    and
        W->>W: controllers and Thymeleaf templates against the stubbed service (TDD)
    end
    B-->>L: -back branch ready
    W-->>L: -web branch ready
    L->>L: merge back + web, "both" tasks, revisor-ddd, mvnw verify, PR
```

A contract change during implementation is requested from the lead, agreed with the other side and recorded in the contract's "Changes" section. When the teammates run as subagents they cannot message each other, so the lead merges their contract reviews (#65, #76) and creates their worktrees from the contract commit (#79).

## Models and modes (chapters 4 and 5)

- Plan (`/plan-feature`) in **plan mode** with Opus (or `opusplan`); implement (`/implement-plan`) with Sonnet in auto-edit or auto mode.
- `buscador-referencias` uses Haiku; `revisor-ddd`, Sonnet.

## Security

- Hooks run with your permissions: the agent cannot edit them (`deny` on `Edit(./.claude/hooks/**)`).
- The Telegram token lives in `.claude/settings.local.json` (ignored by git) and the agent is not allowed to read it.
- `master` is frozen: `deny` on `git push origin master`, and `/commit` refuses to commit on it.

### Security reviews of the code

Three pieces cover security reviews; they complement each other and no other skill or agent overlaps them (`revisor-ddd` reviews DDD and architecture, Claude Code Review bugs and `CLAUDE.md` compliance):

| Piece | Scope | When |
| ----- | ----- | ---- |
| `/security-review` (built into Claude Code) | Only the pending changes of the branch (the diff), in one pass | Before opening a PR that touches security: authentication, roles, ownership checks, tokens, throttling and limits, input validation, headers or CSP |
| `security-audit` skill (`.claude/skills/security-audit/`) | The whole code base, or one focused question in guidance mode | Occasional full audits (for example when closing a phase) and focused questions about a security feature. The full audit is only run when asked explicitly; its reports go outside the repository (by default `~/security-audit-skill/<repo>/run-<N>`), so in a cloud session copy what is worth keeping before the container is reclaimed |
| `security-watch` skill (`.claude/skills/security-watch/`) | What others publish: OWASP changes and vulnerabilities of the dependencies, against the current code | Every month, by a scheduled task of the user's Claude account, or on request (`/security-watch 90`) |

Findings from any of them become GitHub issues, except what can be exploited in the deployed application: the repository is public, so that is told to the user in private. They are not fixed inside an unrelated PR.

## Usage log

When each phase closes, it adds here which plans and PRs these pieces produced and which adjustments were needed. Only the five most recent plans stay in `docs/plans/`; the plans named below are in the git history and as a comment on their issue.

### Phase 1 · Layered monolith (tag `v1-monolito`)

Every functional issue went through `/plan-feature` → plan approved by the user → implementation → PR against `Monolithic` with the `revisor-ddd` review, CI and Claude Code Review. The four back + web issues used the team flow.

| Issue | Plan | Implemented with | PR |
| ----- | ---- | ---------------- | -- |
| #2 | `configure-lombok-immutables` | `implement-plan` | #24 |
| #3 | `document-glossary-layered-architecture` | `implement-plan` | #33, #34 |
| #4 | `in-memory-account-repository` | `implement-plan` | #35 |
| #8 | `rest-web-foundation` | `implement-plan` | #36 |
| #31 | `team-contract-first` | `implement-plan` (its last task, the first team issue, was #5) | #32, #39 |
| #5 | `open-query-list-accounts` | `implement-plan-team` | #39 |
| #6 | `deposits-withdrawals` | `implement-plan-team` | #41 |
| #7 | `money-transfers` | `implement-plan-team` | #43 |
| #11 | `demo-data` | `implement-plan` | #45 |
| #12 | `layered-architecture-rules` | `implement-plan` | #47 |
| #48 | `dark-minimal-web-redesign` | `implement-plan` | #49 |
| #50 | `login-roles` | `implement-plan-team` | #51 |
| #54 | `pending-adr-archunit-rules` | `implement-plan` | #56 |
| #13 | `close-phase-1` | `implement-plan` | #60 |

#9 and #10 (web-only issues) were folded into the team issues #5 and #6 when the backlog was reorganised (#32).

**Adjustments made during the phase**

- CI with Claude: the action had to be pinned, debugged and reverted before the review worked (#26-#28, #30).
- Telegram: `notify.mjs` made compatible with Node 16 (#25) and a `TELEGRAM_DISABLED` switch to silence the notices (#40); they were off from 2026-10-23 until the user turned them back on (2026-10-30).
- Permissions: removed the `deny` on `Write(./.claude/hooks/**)`, which never applied (#44).
- Worktrees: `PostToolUse` hook that cleans merged teammate worktrees and branches (#42).
- Memory between sessions: project status required by CI on every PR that closes an issue (#37), later split into a short status plus annexes to save tokens (#58), and written as it will be after the merge (#59).
- Language: documentation in English from #38; conversation, commits and domain messages stay in Spanish.
- Domain without Lombok (ADR 0009, #53, #55): `check-domain.mjs` rejects any `lombok` import, because ArchUnit cannot see it.

### Phase 2 · Hexagonal architecture (tag `v2-hexagonal`)

Same flow as phase 1, now against `Hexagonal`: `/plan-feature` → plan approved by the user (open questions answered before implementing) → implementation → PR with the `revisor-ddd` review, CI and Claude Code Review → the user merges. Only #18 touched back and web and used the team flow.

| Issue | Plan | Implemented with | PR |
| ----- | ---- | ---------------- | -- |
| #14 | `hexagonal-packages` | `implement-plan` | #61 |
| #15 | `account-repository-ports` | `implement-plan` | #62 |
| #16 | `input-ports` | `implement-plan` | #63 |
| #17 | `domain-events` | `implement-plan` | #64 |
| #18 | `account-factory` | `implement-plan-team` | #65 |
| #19 | `cli-input-adapter` | `implement-plan` | #66 |
| #20 | `wire-core-in-config` | `implement-plan` | #67 |
| #21 | `adapter-tests` | `implement-plan` | #68 |
| #22 | `hexagonal-architecture-rules` | `implement-plan` | #69 |
| #23 | `close-phase-2` | `implement-plan` | #73 |

**Adjustments made during the phase**

- Cloud session: the whole phase was worked from a Claude Code session in the cloud, followed from the phone. The Maven wrapper cannot download its Maven there, so the system `mvn` is used (`mvn verify`); force pushes are refused, so every fix is a new commit.
- Team flow in the cloud (#65): `backend-dev` and `web-dev` ran as subagents in local worktrees without pushing; they could not talk to each other, so the lead merged their contract reviews (agreed in one round). The contract changed the opening of accounts, so the old path stayed alive during the transition (expand → contract).
- Branches: every branch and worktree of a PR is deleted once the user merges it, after checking it is contained in the base branch; recorded as a step of the `implement-plan` skills (#66).
- Telegram notices back on (#62).
- Proving tests can fail: characterization tests for every refactor and every new ArchUnit rule were validated by breaking the code on purpose (red) and reverting (green).
- `revisor-ddd` caught real problems before each PR: a port contract comparing accounts by reference, a property of the in-memory adapter only (#62); a missing 400 test for the currency of REST withdrawals (#68); an ArchUnit rule that only checked `*Queries` because of the `.and()/.or()` precedence, and an `ignoreDependency` that silently dropped two guarantees of the onion (#69).
- The `hexagonal-adapter` skill guided the input ports and the CLI adapter (#63, #66).
- User requests during implementation went into the plan as new tasks before the docs task, in the same PR (the demo operations of #66).
