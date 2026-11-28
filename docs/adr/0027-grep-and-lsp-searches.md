# 0027 · Code searches with Grep and the LSP

- **Status:** accepted · 2026-11-28

## Context

Claude Code and its agents search the code constantly: where a class is used before a refactor, who calls a method, which implementations a port has. The code base is small (~130 production classes), but "who calls this method" by name is ambiguous with plain text search, and the answers must reflect the worktree in progress, including uncommitted changes.

## Decision

- **Grep/Glob for code searches**, directly or through the `buscador-referencias` agent, so that wide searches do not fill the main context.
- **The LSP for Java symbols.** For references, definitions and implementations of Java symbols, the `jdtls-lsp` plugin (Anthropic's official marketplace, Eclipse JDT Language Server) gives Claude Code an `LSP` tool that resolves names like the compiler and sees the current worktree. It is enabled for the project in `.claude/settings.json` (`enabledPlugins`); `buscador-referencias` and `plan-feature` use it first for those questions and fall back to Grep when it is missing or returns nothing.
- `jdtls` is installed per machine and must be on the `PATH` (it needs Java 21, already required by the build). Without it, everything works with Grep.
- No external code index is part of the workflow: no skill or agent depends on one.

## Alternatives

- **Grep only:** simplest, but method-level questions by name are ambiguous and wide questions slower.
- **An external code index or graph:** another tool to install and keep in sync, and an index of the pushed branch does not see the worktree in progress.

## Consequences

- Dependency questions use the LSP when `jdtls` is installed (exact answers, method level included) and Grep otherwise.
- The first LSP query of a session waits for `jdtls` to index the project; it uses noticeably more memory than Grep.
