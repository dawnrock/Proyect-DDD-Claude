# Plan: Video 1 · Hexagonal architecture in action

- **Issue:** [#190](https://github.com/dawnrock/Proyect-DDD-Claude/issues/190) (part of [#189](https://github.com/dawnrock/Proyect-DDD-Claude/issues/189))
- **Type:** feature
- **Phase:** 2 · Hexagonal architecture
- **Base branch:** `Hexagonal`
- **Date:** 2026-11-26 · **revised** 2026-11-28 (no length cap) after the Auth0 series (#196-#199), the CSP (#206), `record` (#219) and code searches with Grep and the LSP (#222)
- **Status:** done (2026-12-01)
- **Total estimate:** ~130 min of work in 13 tasks, plus the user's reviews and the voice recording

## Goal

A video for the user's portfolio website, **as long as the script needs** (decided by the user on 2026-11-28: no fixed cap, within the usual length of a technical explainer, about 2-3 min). It shows monA Bank's hexagonal architecture working in its **realistic mode** (the one on Render): different **input and output adapters** reach the same core through its ports, each one with a **real use case or port** of the app. Viewers should come away understanding why the domain does not know the technology —not even the security, which lives at the edge with Auth0— and what the project gains from that. It is the first video of #189, so it also lays the shared base (folder, brand kit, render script) that the other four reuse.

Agreed with the user (2026-11-26 and 2026-11-28):

- **Narrated video.** Drafts use **Kokoro** (local, free text-to-speech): it is only there to time the edit and hear the script out loud, and it never reaches the published video. The final version uses **the user's own voice**, recorded once, when script and pace are closed.
- **Burnt-in subtitles always**, because web videos usually autoplay muted.
- **The realistic mode is the story:** in `prod` the web, the API and the sign-up only use Auth0 (ADR 0024). The local mode (login form, `POST /api/auth/token`) only exists in development and does not appear.
- HyperFrames skills are installed **only in the working session** (`npx skills add heygen-com/hyperframes`), never committed; `.claude/` does not change.
- HTML compositions are versioned in `portfolio/video/`; MP4 and audio files are **not** committed (they go to a GitHub release when #189 closes).
- monA Bank brand style (ADR 0022, 0023): palette, logo, the A's slant, Tektur and Sora.
- **No test data and no PR numbers on screen** (decided by the user on 2026-11-28): the video explains the steps and the services that are called, without the demo customers' names or amounts, and says the project changed without touching the hexagon by naming the changes, not the pull requests.
- **Working documents in Spanish** (decided by the user on 2026-11-28): storylines, script, storyboard and reviews of each video are written in Spanish, because they are the user's working documents, not project documentation. The project documentation (this plan, the READMEs) stays in English.

### Out of scope

- Videos 2-5 (#191-#194) and the vertical cuts for social media.
- Any change to the app's code (`src/`), the API or `.claude/`.
- Screen captures of the real Auth0 login: this video draws the flow as an animation; the real screens belong to the product demo (#192, recorded on Render).
- Publishing the GitHub release (done once, when #189 closes).
- Background music (can be added later if the user wants it).

## Context

No Java changes: the work is in `portfolio/video/` and the docs. What the video shows comes from the repository as it is today:

| Block | Real element in the repo | Where |
| ----- | ------------------------ | ----- |
| The hexagon | `domain.model`, `domain.service`, `application` (input ports `*Commands`/`*Queries`, output ports), adapters around | `docs/arquitectura/fase-2-hexagonal.md` |
| Input · web | «Entrar con Auth0» (OIDC, Authorization Code with PKCE): `login.html` → `/oauth2/authorization/auth0`, `LinkedOidcUserService` resolves the `sub` to the local user; then a deposit from the account detail with htmx (`DepositWebController`) | `adapter.in`, `adapter.in.web`, ADR 0024 |
| Input · REST | `POST /api/transfers` with an **Auth0 access token**: `Auth0AccessTokens` turns the token into the local user and its roles; `RestExceptionHandler` turns a domain error into a `ProblemDetail` | `adapter.in.rest`, `docs/api/openapi.yaml` |
| Input · CLI | `DomainModelRunner` with the `demo` profile and its `[demo]` trace | `adapter.in.cli` |
| Input · scheduler | `SegmentReviewScheduler`: "who calls the hexagon here is the clock" (`SegmentReviewCommands`) | `adapter.in.scheduler` |
| Security at the edge | Auth0 (ADR 0024) and the Content-Security-Policy (`ContentSecurityPolicies`, ADR 0025) live in the adapters; `application` does not know Spring Security (`theApplicationDoesNotDependOnSpringSecurity`) | `adapter.in`, `HexagonalArchitectureTests` |
| Output · persistence | `CheckingAccountRepository` → `JpaCheckingAccountRepository` (JPA + Flyway; PostgreSQL on Neon / H2) and `InMemoryCheckingAccountRepository` in the tests | `adapter.out.persistence`, `src/test/.../adapter/out/persistence` |
| Output · events | `DomainEventPublisher` → `OutboxDomainEventPublisher` + `OutboxRelay` (ADR 0021) | `adapter.out.event` |
| Output · tax agency | `IncomeVerifier` → `FakeTaxAgencyIncomeVerifier` (segment by verified income) | `adapter.out.taxagency` |
| Protected domain | `CheckingAccount` rejects a withdrawal below what is allowed (`WithdrawalRejected`, R6-R8); `HexagonalArchitectureTests` (`dependenciesPointTowardsTheHexagon`, `theDomainOnlyDependsOnTheJdk`, `dataCarriersAreRecords`…) and `DomainIsolationTests` | `domain.model`, `src/test` |

Notes:

- The issue first named `OutboxRelay` as the scheduler input adapter. The repo's scheduler input adapter is `SegmentReviewScheduler`; `OutboxRelay` belongs to the event output adapter, so it appears there.
- Names are checked with Grep and the Java LSP (`jdtls-lsp`, ADR 0027) when each task is implemented.

Files:

| Area | File | Change |
| ---- | ---- | ------ |
| docs | `portfolio/video/README.md` | New: how to install the skills in the session, preview, voice, render |
| build | `.gitignore` | Ignore `portfolio/video/**/renders/` and the audio of `portfolio/video/**/audio/` |
| docs | `portfolio/video/_shared/` | New: brand kit (tokens, fonts, logo), reused by videos 2-5 |
| docs | `portfolio/video/hexagonal-en-accion/` | New: script, storyboard, composition, subtitles |
| build | `portfolio/video/render.mjs` | New: reproducible render (draft/final) with a duration check |
| docs | `docs/ia/*.md` | Project status, decisions, pending items, history |

Tools in the session: Node 22, ffmpeg/ffprobe, Chromium, Python 3.13 (for Kokoro, `pip install kokoro-onnx soundfile`) and Whisper/Parakeet from the HyperFrames skills for timestamps. Review with the `design:design-critique`, `design:ux-copy` and `design:accessibility-review` skills, and frame checks with Playwright.

## Tasks

### [x] T1 — Base folder and session setup (~10 min)

- **Layer:** build · docs
- **Files:** `portfolio/video/README.md`, `.gitignore`
- **Depends on:** —
- **What to do:**
  1. Install the HyperFrames skills in the session and check where they land; if they land inside the repo (for example `.claude/skills/` or `.agents/`), install them in the user directory instead, so that nothing new appears in `git status`.
  2. Write `portfolio/video/README.md`: purpose (#189), install in the session, preview, draft voice (Kokoro), final voice (user's recording), render, and where the MP4s go (release).
  3. Add to `.gitignore`: `portfolio/video/**/renders/` and `portfolio/video/**/audio/*.wav|*.mp3|*.m4a`.
- **Acceptance criteria:**
  - [x] After installing the skills, `git status` only shows the README and `.gitignore`.
  - [x] An `.mp4` or `.wav` inside `portfolio/video/` does not show up in `git status`.

### [x] T2 — Shared brand kit (~10 min)

- **Layer:** docs
- **Files:** `portfolio/video/_shared/brand.css`, `portfolio/video/_shared/README.md`
- **Depends on:** T1
- **What to do:**
  1. Colour tokens and type scale of ADR 0022/0023 as CSS variables; the A's slant (≈ 12.4°) as a variable for parallelograms.
  2. Tektur and Sora: reference `src/main/resources/static/vendor/` (with their OFL licence) and the logo SVG of `static/brand/` without duplicating them. If the renderer cannot read files outside the composition folder, `render.mjs` (T3) copies them to a temporary folder before rendering; they are never committed twice.
- **Acceptance criteria:**
  - [x] A test page with the kit shows the logo, Tektur and Sora correctly in Chromium (Playwright screenshot). Checked with `hyperframes snapshot`, which drives the same Chromium: logo, Tektur, Sora, JetBrains Mono and the slanted chip at 12.4°.

### [x] T3 — Reproducible render script (~10 min)

- **Layer:** build
- **Files:** `portfolio/video/render.mjs`
- **Depends on:** T2
- **What to do:**
  1. `node portfolio/video/render.mjs <slug> [--draft|--final]`: prepares the shared assets, renders with the HyperFrames CLI to `portfolio/video/<slug>/renders/` at 1920×1080, and muxes the voice from `audio/`.
  2. Reports the duration with `ffprobe` and warns when it goes over the usual length the composition declares (3 min for this video); it never cuts or fails on it.
- **Acceptance criteria:**
  - [x] Rendering a 3 s placeholder composition produces an MP4 1920×1080 and prints its duration; a placeholder over the declared length prints the warning. Also checked: with `audio/draft.wav` the MP4 carries a video and an audio stream.

### [x] T4 — Script in Spanish (~10 min) · **user review**

- **Layer:** docs
- **Files:** `portfolio/video/hexagonal-en-accion/script.md`
- **Depends on:** —
- **What to do:**
  1. Write the narration in Spanish in five blocks, giving each one the time it needs: hexagon, input adapters with security at the edge, output adapters, protected domain, closing. Guide: about 150 words per minute, so a 2-3 min video is roughly 300-450 words; the script sets the length, not the other way round.
  2. Next to each block, the on-screen text (short, readable on a phone) and the real repo elements it names (Context table). Polish it with `design:ux-copy`.
  3. Check every class, route and rule name against the repo (Grep or the `LSP` tool).
- **Acceptance criteria:**
  - [x] The user approves the script (it is the gate for T5-T11). Approved on 2026-11-28 (storyline A; B moved to #191).
  - [x] Every name it shows exists in the repo, and nothing of the local mode (login form, `POST /api/auth/token`) appears.

### [x] T5 — Storyboard (~10 min) · **user review**

- **Layer:** docs
- **Files:** `portfolio/video/hexagonal-en-accion/storyboard.md`
- **Depends on:** T4
- **What to do:**
  1. One row per scene: time, layout (where the hexagon, the adapter and the code go), animation, on-screen text and code fragment.
  2. Optional rough sketch in Excalidraw of the key frames, shown to the user before committing (diagram agreement).
  3. `design:design-critique` over the storyboard: hierarchy, pace, legibility.
- **Acceptance criteria:**
  - [x] At least three different input adapters and three output adapters, each one with a real use case or port, and Auth0 as the way into the web and the API.
  - [x] The user approves the storyboard. Approved on 2026-11-28 as `STORYBOARD.md` (HyperFrames format, 16 frames), reviewed with `design:design-critique`; the closing ends on the one idea, without the brand line or a big logo.

### [x] T6 — Draft voice and timing (~10 min)

- **Layer:** docs
- **Files:** `portfolio/video/hexagonal-en-accion/timing.json`
- **Depends on:** T4
- **What to do:**
  1. Generate the narration with Kokoro, a Spanish voice, into `audio/draft.wav` (not committed).
  2. Get word timestamps with Whisper/Parakeet and derive the start and end of each block into `timing.json`, which the composition reads to sync scenes and subtitles.
- **Acceptance criteria:**
  - [x] `timing.json` has the five blocks; the total length is reported to the user with the draft (no cap). It is finer than planned: one entry per storyboard frame (16), generated per frame by `portfolio/video/draft-voice.mjs`, so the scene times are exact without a transcription pass; total 2:20.

### [x] T7 — Scene 1 · The hexagon (~10 min)

- **Layer:** docs
- **Files:** `portfolio/video/hexagonal-en-accion/index.html` (scene 1), `scenes/01-hexagon.*` if the composition is split
- **Depends on:** T2, T5, T6
- **What to do:**
  1. The hexagon builds up: domain in the centre, application with its ports, adapter slots around, with the brand slant and colours.
  2. Timing taken from `timing.json`.
- **Acceptance criteria:**
  - [x] Draft render of the scene alone; key frames reviewed with Playwright (screenshots at its start, middle and end). Built as a persistent base scene (`compositions/stage.html`: hexagon, doors, outputs) plus one overlay scene per storyboard frame (`f01`…`f16`), timed from `timing.json` by `portfolio/video/sync-timing.mjs`. Frames 1-2 rendered as a 27 s draft and checked with `hyperframes snapshot` (same Chromium as Playwright) and `check` (no errors).

### [x] T8 — Scene 2 · Input adapters and security at the edge (~10 min)

- **Layer:** docs
- **Files:** `portfolio/video/hexagonal-en-accion/` (scene 2)
- **Depends on:** T7
- **What to do:**
  1. Four doors into the same core, one after another: web («Entrar con Auth0» → deposit with htmx), REST (Auth0 access token → transfer → `ProblemDetail` for a domain error), CLI (`[demo]` trace), scheduler (`SegmentReviewScheduler`, "el reloj").
  2. Each door shows a short real fragment (route, class, log line) and lights up the input port it uses.
  3. A beat that shows Auth0 and the CSP as a ring around the doors, never inside the hexagon (`theApplicationDoesNotDependOnSpringSecurity`).
- **Acceptance criteria:**
  - [x] The four adapters appear with fragments copied from the repo, Auth0 in the web and the REST doors; draft render of the scene. Frames 3-8 (`f03`…`f08`): web (Auth0 button, transfer form, balance updated with htmx), REST (`POST /api/transfers`, Auth0 token → local user), terminal (the `[demo]` trace), the three cards merging into `MoneyMovementCommands`, the clock at 03:00 and the `Auth0 · CSP` frame with the bouncing lock. Rendered as a 50 s draft; `check` without errors.

### [x] T9 — Scene 3 · Interchangeable outputs (~10 min)

- **Layer:** docs
- **Files:** `portfolio/video/hexagonal-en-accion/` (scene 3)
- **Depends on:** T7
- **What to do:**
  1. `CheckingAccountRepository`: the JPA adapter (PostgreSQL on Neon / H2) swaps for the in-memory double of the tests without the core noticing.
  2. `DomainEventPublisher` → outbox and relay; `IncomeVerifier` → the simulated tax agency.
- **Acceptance criteria:**
  - [x] Three ports with their real adapters; the swap of the repository adapter is visible; draft render of the scene. Frames 11-13 (`f11`…`f13`): `CheckingAccountRepository` with the plugs PostgreSQL · Neon, H2 · local and En memoria · tests (`JpaCheckingAccountRepository`, `InMemoryCheckingAccountRepository`); `DomainEventPublisher` with `MoneyWithdrawn`/`MoneyDeposited` into the outbox and the relay; `IncomeVerifier` with the simulated tax agency. Rendered with frames 9-10 as a 41 s draft; `check` without errors.

### [x] T10 — Scenes 4 and 5 · Protected domain and closing (~10 min)

- **Layer:** docs
- **Files:** `portfolio/video/hexagonal-en-accion/` (scenes 4-5)
- **Depends on:** T7
- **What to do:**
  1. A withdrawal rejected by `CheckingAccount` (the balance does not move) and the ArchUnit rules that keep the architecture from being broken.
  2. Closing: the one idea over the still hexagon, then the stack (Java 21 · Spring Boot 4.2 · DDD · Hexagonal · Auth0) and the repository link, small. No brand line and no big logo: the logo stays small in the corner for the whole video (user, 2026-11-28).
- **Acceptance criteria:**
  - [x] Draft render of both scenes. Frames 9-10 (zoom into the domain: the transfer from the source to the destination account through `MoneyTransferService`, with `MoneyWithdrawn`/`MoneyDeposited`, and a rejected withdrawal) and 14-16 (the edge changes —Auth0 sign-in, sign-up, API tokens, CSP— and the counter at 0, the arrows pointing inwards with «21 reglas · ArchUnit», the closing on the one idea with the stack and the repository link, no big logo). Rendered as drafts (41 s and 26 s); `check` without errors.

### [x] T11 — Subtitles and full draft (~10 min) · **user review**

- **Layer:** docs
- **Files:** `portfolio/video/hexagonal-en-accion/captions.json` (or `.vtt`), composition
- **Depends on:** T6, T8, T9, T10
- **What to do:**
  1. Burnt-in subtitles from the transcript, in the brand style, legible on a phone and never covering the code.
  2. Full draft render with the Kokoro voice; `design:accessibility-review` over key frames (contrast, text size).
  3. Hand the draft to the user and iterate (back to T4-T10 as needed) until script, pace and look are closed.
- **Acceptance criteria:**
  - [x] Full draft 1920×1080 with subtitles, its length reported. Subtitles come from the storyboard text, timed by the voice (`portfolio/video/captions.mjs`: groups of up to six words, split at punctuation and pauses, none on the closing line, which is already on screen).
  - [x] The user approves the draft, after several rounds: no demo data and no PR numbers on screen, the sockets at the hexagon's corners, and a closing on the one idea that fades to the ground and the fading monA Bank logo, with no stack and no link (this replaces the closing described in T10).

### [x] T12 — Final voice and final render (~10 min, after the user's recording)

- **Layer:** docs
- **Files:** `portfolio/video/hexagonal-en-accion/timing.json`, `captions.json`
- **Depends on:** T11
- **What to do:**
  1. The user records the approved script and shares the audio (into `audio/`, not committed). Recording tips go in the README: quiet room, phone close, one take per block is fine.
  2. Clean it up if needed (ffmpeg: normalise loudness, trim silences), get timestamps, regenerate `timing.json` and the subtitles from the real voice.
  3. `node portfolio/video/render.mjs hexagonal-en-accion --final`.
- **Acceptance criteria:**
  - [x] Final MP4 1920×1080 (length checked by `ffprobe`: 2:24), with the user's voice and subtitles in sync. The user first recorded the 16 blocks (`voice-cuts.json`, joined by `portfolio/video/final-voice.mjs` with no filters or limiter and the Opus notes decoded with `libopus`); in the end they chose their own voice cloned in HeyGen, generated in one call through the HeyGen MCP and cut per block with its word timestamps (`voice-cuts-heygen.json`, user's decision of 2026-12-01). Background music («Epic Hip Hop», Rockot, Pixabay Content License) from start to end, its drop right after the closing line (`music-drop.mjs`).
  - [x] The user approves the final video.

### [x] T13 — Project docs (~10 min)

- **Layer:** docs
- **Files:** `docs/ia/estado-del-proyecto.md`, `docs/ia/decisiones.md`, `docs/ia/pendientes.md`, `docs/ia/historial.md`
- **Depends on:** T12
- **What to do:**
  1. Status: #190 done, next step (the next video of #189).
  2. Decisions: the video conventions (skills only in the session, MP4/audio out of the repo, Kokoro for drafts and the user's voice for the final, burnt-in subtitles, the realistic mode as the story).
  3. Pending: the release with the MP4s when #189 closes; the base to reuse in #191-#194.
- **Acceptance criteria:**
  - [x] The CI check of the project status passes.

## Global acceptance criteria

**Specific:**

- [x] Composition in `portfolio/video/hexagonal-en-accion/`, rendered to an MP4 1920×1080, as long as the approved script needs.
- [x] At least three different input adapters and three output adapters appear, each with a real use case or port, and Auth0 as the way into the web and the API.
- [x] Nothing of the local mode (login form, `POST /api/auth/token`) appears.
- [x] Narration in the user's voice (their own voice cloned in HeyGen, chosen by the user on 2026-12-01; their recording stays as an alternative in `voice-cuts.json`) and burnt-in subtitles; no draft voice in the final video.
- [x] monA Bank brand style; script, storyboard, draft and final video approved by the user.
- [x] No MP4, audio file or HyperFrames skill is committed; `.claude/` unchanged.
- [x] The shared base (`_shared/`, `render.mjs`, README) works for the next videos.

**Fixed:**

- [x] All tasks and their criteria are checked.
- [x] `./mvnw verify` ends in `BUILD SUCCESS` (JUnit + ArchUnit).
- [x] `./mvnw spring-boot:run` starts and `GET /actuator/health` returns `{"status":"UP"}`.
- [x] The phase architecture is respected: n/a (no Java changes), still verified by ArchUnit in `./mvnw verify`.
- [x] The domain only depends on the JDK (rule D1, which also rejects Lombok; ADR 0009 and 0026): n/a (no domain changes), still verified by ArchUnit.
- [x] New tests follow `src/test/CLAUDE.md`: n/a (no Java tests).
- [x] No dependencies added beyond the planned ones: the HyperFrames skills, Kokoro and Whisper are session tools, not dependencies of the app or of Maven, and nothing of them is committed.
- [x] If the API changes: n/a.
- [x] Any new business term is in `docs/dominio/glosario.md`: n/a.
- [x] Documentation written or changed by this plan is in English (the script and on-screen texts are in Spanish: they are content for the user's audience, agreed in #189).
- [x] Project status updated: `estado-del-proyecto.md`, `decisiones.md`, `pendientes.md` and a row in `historial.md`.

## Risks and open questions

- **The skills could install inside the repo.** T1 checks it before anything else; if so, they go to the user directory.
- **Fonts and logo outside the composition folder.** If the renderer does not read them, `render.mjs` copies them at render time (T2-T3), without duplicating them in git.
- **Kokoro in Spanish** has few voices and sounds robotic; that is fine for drafts. If it cannot be installed, the drafts are timed with silent placeholders at 150 words per minute.
- **Render time in the cloud container**: a 3 min video at 30 fps is ~5,400 frames; the drafts can render at lower resolution or frame rate to iterate faster.
- **Length versus attention**: with no cap, the risk is a video that drags. T4 and T11 check the pace with `design:design-critique`; every block must earn its time, and the user decides the final length.
- **The user's reviews are gates** (T4, T5, T11, T12): the work stops there until the user answers.
- **Each cloud session starts clean:** the skills and Kokoro are installed again in each session (documented in the README).
