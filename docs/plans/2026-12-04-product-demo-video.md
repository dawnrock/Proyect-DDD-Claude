# Plan: Video 3 · monA Bank product demo

- **Issue:** [#192](https://github.com/dawnrock/Proyect-DDD-Claude/issues/192) (part of [#189](https://github.com/dawnrock/Proyect-DDD-Claude/issues/189))
- **Type:** feature
- **Phase:** 2 · Hexagonal architecture
- **Base branch:** `Hexagonal`
- **Date:** 2026-12-04
- **Status:** in progress
- **Total estimate:** ~90 min (6 tasks), in two parts

## Goal

A video of about 80 s, `portfolio/video/demo-producto/`, with the app working end to end: the logo intro and the two doors on Render, the language selector (Spanish, English, Catalan, Basque), Auth0 as the identity provider, then the customer's account (IBAN, balance, segment), a deposit, an approved and a rejected withdrawal, a transfer, «Abrir otra cuenta», and amounts and dates in each language's format. **Two parts**, like #193 and #194: capture script, scenes and a draft now; the HeyGen voice and the final render in January; this PR says «Refs #192».

## Where it is recorded (the user's decision of 2026-12-04, «Mixta»)

Signing in through Auth0 needs a browser that types the test user's password, and the session's credentials only travel in HTTP headers, so the password cannot reach the browser without going through the chat or the repository. Instead:

- **On Render** (public, no sign-in): the intro, the doors, the language selector and Auth0's Universal Login page (nothing typed in it). The environment allows `proyect-ddd-claude.onrender.com`, the Auth0 tenant and `cdn.auth0.com`.
- **Locally with the `demo` profile** (the same code, fictitious data: Ada Lovelace, `example.com`, the public `demo` password of the README): everything behind the sign-in. The scene says so on screen.
- **Deviation from the issue:** the «Confirma tu correo» page (#233) is only reachable after an Auth0 sign-in with an unverified e-mail, so the video says the rule over the Auth0 screen instead of showing the page.

## Tasks

### [x] T1 — Capture script (~25 min)

- **Files:** `portfolio/video/demo-producto/capture.mjs`, `.gitignore` (`portfolio/video/**/clips/`).
- **What:** Playwright records one clip per segment (`render`, `account`, `operations`, `languages`) at 1920×1080 into `demo-producto/clips/` (out of git) and converts it to H.264; it fails with a clear message when Render or the local app does not answer.
- **Acceptance criteria:**
  - [x] Reproducible: the same command records the same clips; no credential besides the public `demo` password.

### [x] T2 — Storyboard (~10 min)

- **Acceptance criteria:**
  - [x] No volatile numbers in the narration; no personal data on screen.

### [x] T3 — Scenes (~30 min)

- **Acceptance criteria:**
  - [x] `hyperframes check` without errors; key frames reviewed with snapshots.

### [x] T4 — Draft with the draft voice (~10 min)

- **Acceptance criteria:**
  - [x] Draft MP4 1920×1080 shared with the user.

### [x] T5 — Docs of part 1 (~5 min)

- **Acceptance criteria:**
  - [x] `docs/ia/*` and the videos' README updated; the PR says «Refs #192».

### [ ] T6 — Part 2 (January): HeyGen voice, final render, the user's review

## Global acceptance criteria

**Specific:**

- [ ] Reproducible capture script; composition in `portfolio/video/demo-producto/`, rendered to an MP4 1920×1080 (final in part 2).
- [ ] No secret or personal data in the repository or in the video.
- [ ] monA Bank brand; reviewed by the user.

**Fixed:**

- [ ] All tasks and their criteria are checked (T6 in part 2).
- [ ] `./mvnw verify` ends in `BUILD SUCCESS` (JUnit + ArchUnit).
- [ ] `./mvnw spring-boot:run` starts and `GET /actuator/health` returns `{"status":"UP"}`.
- [ ] The phase architecture is respected: n/a (no Java changes).
- [ ] The domain only depends on the JDK: n/a.
- [ ] New tests follow `src/test/CLAUDE.md`: n/a.
- [ ] No dependencies added beyond the planned ones (Playwright is the container's, not the project's).
- [ ] If the API changes: n/a.
- [ ] Any new business term is in `docs/dominio/glosario.md`: n/a.
- [ ] Documentation written or changed by this plan is in English (the video's working documents are in Spanish).
- [ ] Project status updated: `estado-del-proyecto.md`, `decisiones.md`, `pendientes.md` and a row in `historial.md`.

## Risks and open questions

- **Decided by the user (2026-12-04):** everything now, voice in January; mixed recording (Render public, local behind the sign-in).
- Render's free plan sleeps: the script waits for `/actuator/health` before recording.
