# Portfolio videos

Short videos that present monA Bank in the user's portfolio website ([#189](https://github.com/dawnrock/Proyect-DDD-Claude/issues/189)): the hexagonal architecture, the move from layers to hexagonal, the product, the way of working with Claude Code and the quality figures. They tell the **realistic mode**, the one running on Render (Auth0 only, ADR 0024).

Each video is a [HyperFrames](https://github.com/heygen-com/hyperframes) project: plain HTML, CSS and a paused GSAP timeline that the CLI seeks frame by frame and renders to MP4. Only the source is versioned; the MP4s and the audio are not (they go to a GitHub release when #189 closes).

| Folder | Video | Issue |
| ------ | ----- | ----- |
| `_shared/` | Brand kit shared by every video (tokens, fonts and logos taken from `src/main/resources/static/`) | #189 |
| `hexagonal-en-accion/` | Hexagonal architecture in action | #190 |
| `monolito-a-hexagonal/` | From the layered monolith to the hexagonal architecture | #191 |
| `demo-producto/` | monA Bank product demo: clips of the real app recorded by `capture.mjs` (Render for the public pages, the local `demo` profile behind the sign-in), laid out by `scenes.mjs` | #192 |
| `trabajo-con-ia/` | How I work with AI, from the issue to production | #193 |
| `ficha-calidad/` | monA Bank's quality card (figures read from the repository by `collect.mjs`) | #194 |

## Set up a session

The tools live outside the repository and are installed again in every new cloud session (they are not dependencies of the app or of Maven, and nothing of them is committed):

```bash
npx skills add heygen-com/hyperframes -g -y -a claude-code
```

This copies the HyperFrames skills to `~/.claude/skills/` (never into `.claude/` of the repository). The CLI runs through the skills' launcher, from the video's folder:

```bash
node ~/.claude/skills/hyperframes/scripts/plugin-cli.mjs <command>
```

The container already has Node 22, ffmpeg/ffprobe and Chromium. For the draft voice (Kokoro, below) it also needs Python 3.10+:

```bash
pip install kokoro-onnx soundfile
```

HyperFrames generates a `CLAUDE.md` and an `AGENTS.md` in each project it scaffolds; they are ignored by git, so they never change the repository's agent instructions.

## Work on a video

1. **Sync the timing:** `node portfolio/video/sync-timing.mjs <slug>` copies the frame times of `<slug>/timing.json` into `index.html` (each scene's `data-start`/`data-duration`) and into the `/* timing:begin */ … /* timing:end */` block of each scene, so a new voice re-times the whole video.
2. **Prepare the brand assets:** `node portfolio/video/render.mjs <slug> --prepare` copies the fonts and logos of `_shared/` into `<slug>/assets/brand/` (ignored by git: the originals stay in `src/main/resources/static/`).
3. **Preview:** from `portfolio/video/<slug>/`, `node ~/.claude/skills/hyperframes/scripts/plugin-cli.mjs preview`.
4. **Check:** `node ~/.claude/skills/hyperframes/scripts/plugin-cli.mjs check --json` and fix every error.
5. **Render:** `node portfolio/video/render.mjs <slug> --draft` (fast, lower quality) or `--final`. The MP4 lands in `<slug>/renders/` with the voice of `<slug>/audio/draft.*` or `final.*` (`.wav`, `.m4a` or `.mp3`) when it exists, and the script prints its size and length. It never cuts a video: when `<slug>/video.json` declares a `usualLengthSeconds` and the video is longer, it only warns.

## Voice and subtitles

- **Drafts** are narrated with **Kokoro**, a free local text-to-speech, only to time the edit and hear the script out loud. The draft voice never reaches a published video.
- **The final version** uses **the user's own voice**, recorded once the script and pace are approved. Put the recording in `<slug>/audio/final.m4a` (or `.wav`, `.mp3`; ignored by git); the draft voice goes in `audio/draft.wav`.
- `node portfolio/video/draft-voice.mjs <slug>` reads the `- voiceover:` line of each frame of `<slug>/STORYBOARD.md`, narrates it with Kokoro (the Spanish voice `ef_dora`), joins the frames with a short pause into `<slug>/audio/draft.wav` and writes `<slug>/timing.json`: the start and end of each frame, which the composition reads to sync the scenes.
- **Frames longer than their sentence:** `<slug>/video.json` → `frameMinSeconds` (seconds by frame number) makes `draft-voice.mjs` and `final-voice.mjs` pad a frame with silence after its sentence until it lasts that long, for a scene that needs more time than its words, such as a recorded clip of the app (#192).
- `node portfolio/video/final-voice.mjs <slug>` builds the final voice from the user's recordings, one per block (`<slug>/audio/blocks/NN.ogg`) or a single take (`<slug>/audio/take.*`), all ignored by git. `<slug>/voice-cuts.json` says which recording each frame comes from (and, for a single take, where its block starts and ends). The script finds where the speech starts and ends, cuts each block with a small margin, fades the background noise of that margin in and out, and joins the blocks to `<slug>/audio/final.wav`. It also rewrites `timing.json`, including where each frame's last word ends (`voiceEnd`). The voice itself is left untouched: no filters, no denoise, no limiter, only one fixed gain per block so that every block has the same loudness and no true peak goes above −1 dBTP. Opus recordings (chat voice notes) are decoded with `libopus`: ffmpeg's built-in Opus decoder adds bursts of distortion to them.
- `node portfolio/video/captions.mjs <slug> [--voice draft|final] [--skip <frames>]` writes the burnt-in subtitles from the storyboard text, `timing.json` and the pauses of the voice, with no transcription (Whisper needs huggingface.co, which this environment's network does not allow).
- **HeyGen voice (videos 2-5, the user's decision of 2026-12-02):** the narration uses the voice of the user's HeyGen avatar. `node portfolio/video/heygen-voice.mjs <slug> --text` prints the text to synthesise (the storyboard voiceovers, one paragraph per frame, with the words the voice mispronounces written as they are said: `video.json` → `spoken` plus the series' defaults). Claude sends it in **one** `create_speech` call of the HeyGen MCP with word timestamps and saves the response; `--split <response.json>` downloads the audio, checks the word count, cuts one WAV per frame at the middle of the pauses (`audio/heygen/NN.wav`) and writes `voice-cuts-heygen.json`. Then `final-voice.mjs <slug> --cuts voice-cuts-heygen.json`. The environment must allow `resource2.heygen.ai` (where HeyGen leaves the audio).
- **Background music:** `node portfolio/video/music-align.mjs <slug>` places a ready-made track (`<slug>/video.json` → `music`: file in `audio/`, ignored by git, the second of its drop, credit and licence) so that its drop lands where `music-drop.mjs` says: by default (`music.dropOn: "last-line-end"`) just after the last word of the closing line, or at the start of the last frame with `"last-frame-start"`. `render.mjs` mixes it under the voice: sidechain ducking, louder from the drop on, and the mix brought to −18 LUFS with a fixed gain (no limiter, so no true peak above −1 dBTP). `music-lyria.py` generates one with Google Lyria RealTime instead, but it needs WebSockets, which the cloud environment's proxy does not allow.
- **Subtitles are always burnt in**: on a website videos usually autoplay muted.

### Recording tips

- A quiet room with soft furniture; the phone or microphone about a hand's width from the mouth.
- Read the approved script calmly; one take per block is fine, pauses are trimmed afterwards.
- Any common format works (`.m4a`, `.mp3`, `.wav`).

## Rules for every video

- Only what exists in the repository, as it is today: names, routes and figures are checked against the code (Grep or the Java LSP, ADR 0027).
- The monA Bank brand (ADR 0022 and 0023): palette, logo, the A's slant, Tektur for titles and Sora for text.
- On-screen texts and narration in Spanish; code exactly as in the repository.
- Working documents of each video (`STORYLINES.md`, `script.md`, the storyboard, reviews) in Spanish: they are the user's working documents, not project documentation (decided by the user on 2026-11-28). This README and `_shared/README.md` stay in English.
- Length: whatever the script needs, within the usual length of the kind of video (about 2-3 min for an explainer).
- No secrets or personal data on screen.
