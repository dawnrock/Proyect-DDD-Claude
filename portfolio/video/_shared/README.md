# Shared brand kit

What every portfolio video uses to look like monA Bank (ADR 0022 and 0023).

| File | What it is |
| ---- | ---------- |
| `brand.css` | `@font-face` for Tektur and Sora, the palette, the A's slant and a type scale for 1920×1080 |
| `assets.json` | The files `render.mjs --prepare` copies from `src/main/resources/static/` into `<video>/assets/brand/` |

A composition links the kit with `<link rel="stylesheet" href="assets/brand/brand.css">` (HyperFrames only resolves asset paths under `assets/`). The fonts keep their OFL licence next to them; the copies in `assets/brand/` are ignored by git, so the originals stay the only versioned copy.

Code fragments use JetBrains Mono, one of the fonts HyperFrames bundles, so it needs no file.
