# Plan: Video 2 · From the layered monolith to the hexagon

- **Issue:** [#191](https://github.com/dawnrock/Proyect-DDD-Claude/issues/191) (part of [#189](https://github.com/dawnrock/Proyect-DDD-Claude/issues/189))
- **Type:** feature
- **Phase:** 2 · Hexagonal architecture
- **Base branch:** `Hexagonal`
- **Date:** 2026-12-02
- **Status:** done
- **Total estimate:** ~120 min (7 tasks)

## Goal

The second portfolio video, `portfolio/video/monolito-a-hexagonal/`: (1) the same current-account domain as a layered monolith (`v1-monolito`) and then as ports and adapters (`v2-hexagonal`), following one transfer in both; (2) storyline B, «Cambia el borde, no el centro»: three edge changes (Auth0, PostgreSQL on Neon, CSP) while the hexagon stays still, with the core files counter at 0. Same series rules as video 1 (#190): monA Bank brand, burnt-in subtitles, no demo data, no PR numbers, background music «Epic Hip Hop» with its drop right after the closing line.

**Voice (the user's decision of 2026-12-02):** the narration is generated with the user's HeyGen avatar voice through the HeyGen MCP, in one call, and cut per storyboard frame with its word timestamps; no avatar on screen. To make that repeatable for videos 2-5 the cutting becomes a script (`portfolio/video/heygen-voice.mjs`), which video 1 did by hand.

### Out of scope

- Videos 3-5 (#192-#194) and the #189 release.
- Changing `Monolithic` (frozen): every phase-1 fact comes from the `v1-monolito` tag.

## Context

Facts checked in the repository (internal, not for the video):

| Claim in the script | Evidence |
| ------------------- | -------- |
| Four layers, each calls the one below, checked by ArchUnit | `v1-monolito`: `LayeredArchitectureTests.las_capas_solo_dependen_hacia_abajo` (Presentation → Application → Domain / Persistence) |
| The transfer in phase 1: controller → concrete service → concrete in-memory repositories | `v1-monolito`: `presentation.rest.TransferController`, `application.CheckingAccountService`, `persistence.InMemoryCheckingAccountRepository`; `docs/arquitectura/comparativa-capas-hexagonal.md` |
| `MoneyTransferService` did not change a line between the phases | `git diff v1-monolito v2-hexagonal` of the class (package rename aside): empty |
| Phase 2 rules: every dependency points to the hexagon | `HexagonalArchitectureTests` |
| Auth0, PostgreSQL on Neon and the CSP did not change a file of `domain` or `application` | merge diffs of PRs #154, #200-#203 and #216: 0 core files each |
| Both versions are deployed on Render | #85, #86 (`docs/deploy/render.md`) |
| A new need, alerting on repeated attacks, was one new output port in `application` plus an adapter | #232 (PR #248, ADR 0031): `application.SecurityAlerts` (interface) and `adapter.out.telegram.TelegramSecurityAlerts`; no file of `domain` changed |

| Area | File | Change |
| ---- | ---- | ------ |
| `portfolio/video/` | `heygen-voice.mjs` (new) | `--text`: prints the speech text (storyboard voiceovers, with the pronunciation map of `video.json`); `--split <speech.json>`: downloads the audio, checks the word count, cuts one WAV per frame at the middle of the pauses and writes `voice-cuts-heygen.json` (and a `timing.json` skeleton) |
| `portfolio/video/monolito-a-hexagonal/` | new video | Spanish working documents (`guion.md`, `STORYBOARD.md`), `video.json`, `index.html`, `compositions/` (a stage with the layers that turn into the hexagon, one scene per frame, captions) |
| `portfolio/video/README.md` | docs | The HeyGen voice workflow |

## Tasks

### [x] T1 — `heygen-voice.mjs` (~20 min)

- **Layer:** docs (tooling)
- **Files:** `portfolio/video/heygen-voice.mjs`, `portfolio/video/README.md`
- **Depends on:** —
- **What to do:** the two modes above; it fails if the timestamps do not have the storyboard's word count. Checked by re-splitting video 1's saved narration: the same 16 cuts as by hand.
- **Acceptance criteria:**
  - [x] Video 1's `speech.json` splits into the same 16 blocks (start and end within 10 ms of the manual cut).

### [x] T2 — Script and storyboard (~15 min)

- **Layer:** docs
- **Files:** `monolito-a-hexagonal/guion.md`, `STORYBOARD.md`, `video.json`, `meta.json`, `hyperframes.json`
- **Depends on:** —
- **What to do:** 16 frames (part 1: hook, layers, the transfer in layers, the coupling, the inversion, the transfer in the hexagon, what did not change, the new rules; part 2: the edge moves, Auth0, PostgreSQL, CSP, the counter at 0, a new port for the security alerts (added on 2026-12-04, after reviewing the project's updates), both versions on Render, closing), every claim from the table above.
- **Acceptance criteria:**
  - [x] No class, number or claim that is not in the evidence table; no demo data, no PR numbers. The phase-2 input port shown is `CheckingAccountCommands`, the one of the `v2-hexagonal` tag (today split by use case, #174). `guion.md` is generated from the storyboard's voiceovers.

### [x] T3 — Narration with the HeyGen voice (~10 min)

- **Layer:** docs
- **Files:** `voice-cuts-heygen.json`, `timing.json`
- **Depends on:** T1, T2
- **What to do:** one `create_speech` call with `heygen-voice.mjs --text`, then `--split`, `final-voice.mjs --cuts voice-cuts-heygen.json` and a Whisper check of the technical words.
- **Acceptance criteria:**
  - [x] 16 blocks; the transcription recognises the technical terms. Frames 1-13 and 15-16 come from the `create_speech` call of 2026-12-02; then the free speech of December ran out (`insufficient_credit`), so frame 14 and frame 1 with «Monei Bank» (the user's correction) come from two avatar videos (the user's decision), cut at their pauses.

### [x] T4 — Stage and scenes (~40 min)

- **Layer:** docs
- **Files:** `index.html`, `compositions/*.html`
- **Depends on:** T2
- **What to do:** a stage with the four layers that fold into the hexagon (part 1) and then stays still while the edge cards flip (part 2); one overlay scene per frame; the brand rules of video 1 (minimum text sizes, slant, colours, logo).
- **Acceptance criteria:**
  - [x] `hyperframes check` without errors; key frames reviewed with snapshots (14 instants; overlapping labels in frames 3, 7 and 14 fixed). The remaining contrast warnings are the slanted cards, whose `::before` background the checker cannot see, as in video 1.

### [x] T5 — Captions, music and render (~10 min)

- **Layer:** docs
- **Files:** `captions.json`, `compositions/captions.html`
- **Depends on:** T3, T4
- **What to do:** `sync-timing`, `captions`, `music-align` (same track, drop after the closing line), `render.mjs --final`.
- **Acceptance criteria:**
  - [x] MP4 1920×1080 (1:50); the drop lands after the last word (98.6 s); the mix at −18 LUFS, true peak −2.1 dBTP.

### [x] T6 — Docs (~5 min)

- **Layer:** docs
- **Files:** `docs/ia/*`, plan
- **Depends on:** T5
- **What to do:** status, decisions (HeyGen voice for the whole series, `heygen-voice.mjs`), pending (the #189 release), history.
- **Acceptance criteria:**
  - [x] The CI check of the project status passes.

## Global acceptance criteria

**Specific:**

- [x] Composition in `portfolio/video/monolito-a-hexagonal/`, rendered to an MP4 1920×1080 (issue criterion).
- [x] Everything shown of each phase comes from its branch, tag or history (issue criterion).
- [x] monA Bank brand; the user reviews the video (they review the rendered MP4 in the PR; the advance-issues agreement of 2026-11-17 means no gate in between).
- [x] No MP4 or audio committed.

**Fixed:**

- [x] All tasks and their criteria are checked.
- [x] `./mvnw verify` ends in `BUILD SUCCESS` (JUnit + ArchUnit).
- [x] `./mvnw spring-boot:run` starts and `GET /actuator/health` returns `{"status":"UP"}`.
- [x] The phase architecture is respected: n/a (no Java changes), still verified by ArchUnit.
- [x] The domain only depends on the JDK: n/a (no domain changes), still verified by ArchUnit.
- [x] New tests follow `src/test/CLAUDE.md`: n/a (no Java tests).
- [x] No dependencies added beyond the planned ones (or justified in an ADR).
- [x] If the API changes: n/a.
- [x] Any new business term is in `docs/dominio/glosario.md`: n/a.
- [x] Documentation written or changed by this plan is in English (the video's working documents are in Spanish, CLAUDE.md exception).
- [x] Project status updated: `estado-del-proyecto.md`, `decisiones.md`, `pendientes.md` and a row in `historial.md`.

## Risks and open questions

- **Decided by the user (2026-12-02):** HeyGen avatar voice only (no avatar on screen) and the same music as video 1, for videos 2-5.
- The HeyGen Free plan may limit how much speech can be generated; one call per video keeps it to a minimum.
