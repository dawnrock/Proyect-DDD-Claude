# Plan: Video 1 update · no rule count, Telegram as the fourth output, «Monei Bank»

- **Issue:** [#250](https://github.com/dawnrock/Proyect-DDD-Claude/issues/250) (part of [#189](https://github.com/dawnrock/Proyect-DDD-Claude/issues/189))
- **Type:** fix
- **Phase:** 2 · Hexagonal architecture
- **Base branch:** `Hexagonal`
- **Date:** 2026-12-04
- **Status:** done
- **Total estimate:** ~30 min (3 tasks)

## Goal

Video 1 («Arquitectura hexagonal en acción», #190) went out of date after #232: it says «veintiuna reglas de ArchUnit» while `HexagonalArchitectureTests` has 22, and it shows three outputs while the security alerts are a fourth (`application.SecurityAlerts`, `adapter.out.telegram.TelegramSecurityAlerts`). The user also corrected the pronunciation of the bank: «Monei Bank», not «Mona Bank» (frames 1-4). The user's decision of 2026-12-04: «Número y Telegram».

### Out of scope

- Any other change of content; the rest of the video stays as approved.

## Context

| Area | File | Change |
| ---- | ---- | ------ |
| Script | `STORYBOARD.md`, `script.md`, `guion-para-grabar.md` | Frame 13 gains «Y si un ataque se repite, la aplicación avisa por otro puerto, y Telegram lo entrega.»; frame 15 says «las reglas de ArchUnit», without a number |
| Scenes | `compositions/stage.html`, `f13-taxagency.html`, `f15-archunit.html` | Fourth output «Avisos · Telegram» with its own socket (middle of the application hexagon's lower-right side); `SecurityAlerts` and `TelegramSecurityAlerts` in frame 13; «Reglas de ArchUnit» |
| Voice | `voice-cuts-heygen.json`, `audio/heygen/` (out of git) | Frames 1-4 and the two new sentences from the user's avatar videos (the month's free speech is used up): frame 13 is its old take plus the new sentence |

## Tasks

### [x] T1 — Script and scenes (~10 min)

- **Layer:** docs
- **Files:** the script documents and the three scenes above
- **Depends on:** —
- **Acceptance criteria:**
  - [x] No rule count on screen or in the narration; the fourth output appears when the voice names it.

### [x] T2 — Voice, timing, captions, music and render (~15 min)

- **Layer:** docs
- **Files:** `voice-cuts-heygen.json`, `timing.json`, `captions.json`, `compositions/*`
- **Depends on:** T1
- **Acceptance criteria:**
  - [x] `hyperframes check` without errors; frames 1, 13 and 15 reviewed with snapshots (the tax agency now dims when the voice moves to the alerts); MP4 1920×1080, 2:28, with the drop after the closing line (137.0 s); the transcription hears the bank as «Monet Bank». The check found a caption that ended before it started: `captions.mjs` now keeps its cuts in order (a letter-count estimate could land before a cut moved to a pause).

### [x] T3 — Docs (~5 min)

- **Layer:** docs
- **Files:** `docs/ia/*`, plan
- **Depends on:** T2
- **Acceptance criteria:**
  - [x] The CI check of the project status passes.

## Global acceptance criteria

**Specific:**

- [x] The video says no number of rules and shows the four outputs (issue criterion).
- [x] MP4 rendered; the music still drops after the closing line (issue criterion).

**Fixed:**

- [x] All tasks and their criteria are checked.
- [x] `./mvnw verify` ends in `BUILD SUCCESS` (JUnit + ArchUnit).
- [x] `./mvnw spring-boot:run` starts and `GET /actuator/health` returns `{"status":"UP"}`.
- [x] The phase architecture is respected: n/a (no Java changes), still verified by ArchUnit.
- [x] The domain only depends on the JDK: n/a, still verified by ArchUnit.
- [x] New tests follow `src/test/CLAUDE.md`: n/a.
- [x] No dependencies added beyond the planned ones (or justified in an ADR).
- [x] If the API changes: n/a.
- [x] Any new business term is in `docs/dominio/glosario.md`: n/a.
- [x] Documentation written or changed by this plan is in English (the video's working documents are in Spanish).
- [x] Project status updated: `estado-del-proyecto.md`, `decisiones.md`, `pendientes.md` and a row in `historial.md`.

## Risks and open questions

- **Decided by the user (2026-12-04):** «Número y Telegram» and the «Monei Bank» pronunciation.
- The new sentences come from avatar videos, not from `create_speech`; the timbre is the same voice, with slightly different prosody.
