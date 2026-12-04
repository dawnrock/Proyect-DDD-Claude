#!/usr/bin/env node
// Escenas de la demo de producto (#192): un fotograma por clip de capture.mjs, dentro de una ventana, más el cierre.
// Los clips son <video> con su duración (el hueco del fotograma), así que este script escribe las escenas a partir de
// timing.json: se vuelve a ejecutar cuando cambia la voz, antes de sync-timing.mjs.
//
//   node portfolio/video/demo-producto/scenes.mjs && node portfolio/video/sync-timing.mjs demo-producto --hold 8

import { readFileSync, writeFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const dir = dirname(fileURLToPath(import.meta.url));
const TB = '/* timing:begin */ const T = {"total":0,"frames":{}}; /* timing:end */';
const timing = JSON.parse(readFileSync(join(dir, 'timing.json'), 'utf8'));
const HOLD = 8;
const total = timing.frames.at(-1).end + HOLD;
const slotOf = (n) => {
  const i = timing.frames.findIndex((f) => f.frame === n);
  const end = i + 1 < timing.frames.length ? timing.frames[i + 1].start : total;
  return Number((end - timing.frames[i].start).toFixed(3));
};

const CLIPS = ['01-intro', '02-languages', '03-auth0', '04-account', '05-deposit-withdrawal', '06-rejected', '07-transfer',
  '08-another-languages'];
/** La ventana: el clip al 78 %, centrado entre la etiqueta de arriba y los subtítulos de abajo. */
const W = { left: 211, top: 70, width: 1498, height: 842 };

CLIPS.forEach((clip, k) => {
  const n = k + 1;
  const id = `f${String(n).padStart(2, '0')}`;
  writeFileSync(join(dir, 'compositions', `${id}-${clip.slice(3)}.html`), `<template>
  <!-- Demo de producto (#192) · fotograma ${n}: el clip clips/${clip}.mp4 de capture.mjs dentro de la ventana. Lo escribe scenes.mjs. -->
  <style>
    #root { position: absolute; inset: 0; }
    .d-window { position: absolute; left: ${W.left}px; top: ${W.top}px; width: ${W.width}px; height: ${W.height}px;
      border: 2px solid var(--mona-line-strong); background: var(--mona-ground); overflow: hidden; }
    .d-window video { position: absolute; inset: 0; width: 100%; height: 100%; object-fit: cover; }
  </style>
  <div id="root" data-composition-id="${id}" data-width="1920" data-height="1080">
    <div id="${id}-window" class="d-window" data-layout-ignore>
      <video id="${id}-clip" class="clip" src="clips/${clip}.mp4" muted playsinline data-start="0" data-duration="${slotOf(n)}" data-track-index="0"></video>
    </div>
  </div>
  <script>
    ${TB}
    const tl = gsap.timeline({ paused: true });
    // Un fundido corto entre clips
    tl.fromTo("#${id}-window", { opacity: 0 }, { opacity: 1, duration: 0.3, ease: "power2.out" }, 0);
    window.__timelines["${id}"] = tl;
  </script>
</template>
`);
});

const l1 = ['monA', 'Bank:', 'hecho', 'con', 'DDD,'];
const l2 = ['arquitectura', 'hexagonal', 'y', 'Auth0.'];
const words = (ws, accent) => ws.map((w) => `<span class="f09-word${w === accent ? ' f09-accent' : ''}">${w}</span>`).join('');
writeFileSync(join(dir, 'compositions', 'f09-closing.html'), `<template>
  <!-- Demo de producto (#192) · fotograma 9 · Cierre, como en el resto de la serie: la idea palabra a palabra mientras rompe la música, el stack y las direcciones; después, fundido al fondo y el logo de monA Bank que se desvanece. -->
  <style>
    #root { position: absolute; inset: 0; }
    .f09-at { position: absolute; transform: translate(-50%, -50%); white-space: nowrap; text-align: center; }
    .f09-idea { font-family: var(--mona-display); font-weight: 700; font-size: 64px; color: var(--mona-ink); }
    #f09-line-1 { left: 960px; top: 380px; }
    #f09-line-2 { left: 960px; top: 460px; }
    .f09-word { display: inline-block; margin: 0 0.12em; }
    .f09-accent { color: var(--mona-rise); }
    .f09-texture { font-family: var(--mona-code); font-size: var(--mona-size-texture); color: var(--mona-ink-2); }
    #f09-stack { left: 960px; top: 600px; }
    #f09-links { left: 960px; top: 680px; color: var(--mona-flat); }
    #f09-backdrop { position: absolute; inset: 0; background: var(--mona-ground); }
    #f09-logo-place { left: 960px; top: 520px; }
    #f09-logo { display: block; width: 640px; }
  </style>
  <div id="root" data-composition-id="f09" data-width="1920" data-height="1080">
    <div id="f09-line-1" class="f09-at f09-idea">${words(l1)}</div>
    <div id="f09-line-2" class="f09-at f09-idea">${words(l2, 'Auth0.')}</div>
    <div id="f09-stack" class="f09-at f09-texture">Java 21 · Spring Boot 4.2 · DDD · Hexagonal · Auth0</div>
    <div id="f09-links" class="f09-at f09-texture">proyect-ddd-claude.onrender.com · github.com/dawnrock/Proyect-DDD-Claude</div>
    <div id="f09-backdrop"></div>
    <div id="f09-logo-place" class="f09-at" data-hold="true"><img id="f09-logo" src="assets/brand/logo-stacked.svg" alt="monA Bank" /></div>
  </div>
  <script>
    ${TB}
    const D = T.frames[9].end - T.frames[9].start;
    const slot = T.total - T.frames[9].start;
    const tl = gsap.timeline({ paused: true });
    tl.fromTo(".f09-word", { opacity: 0, filter: "blur(6px)" },
      { opacity: 1, filter: "blur(0px)", duration: 0.13, ease: "power2.out", stagger: D / ${l1.length + l2.length + 1} }, 0.05);
    tl.fromTo(["#f09-stack", "#f09-links"], { opacity: 0, y: 12 }, { opacity: 1, y: 0, duration: 0.5, stagger: 0.3 }, D + 0.1);
    // El stack y las direcciones se leen un momento; después, todo se funde al fondo y aparece el logo en el centro.
    tl.fromTo("#f09-backdrop", { opacity: 0 }, { opacity: 1, duration: 1.0, ease: "power2.inOut" }, slot - 3.6);
    tl.to([".f09-idea", "#f09-stack", "#f09-links"], { opacity: 0, filter: "blur(6px)", duration: 0.8, ease: "power2.in" }, slot - 3.6);
    tl.fromTo("#f09-logo", { opacity: 0, scale: 0.96 }, { opacity: 1, scale: 1, duration: 1.0, ease: "power2.out" }, slot - 2.7);
    tl.to("#f09-logo", { opacity: 0, duration: 1.0, ease: "power2.inOut" }, slot - 1.1);
    window.__timelines["f09"] = tl;
  </script>
</template>
`);

writeFileSync(join(dir, 'compositions', 'stage.html'), `<template>
  <!-- Escena base de la demo de producto (#192): la etiqueta que dice dónde se grabó cada tramo (Render o local). Lo escribe scenes.mjs. -->
  <style>
    #root { position: absolute; inset: 0; }
    .st-tag { position: absolute; left: 960px; top: 36px; transform: translate(-50%, -50%); white-space: nowrap;
      font-family: var(--mona-text); font-weight: 600; font-size: 28px; color: var(--mona-ink-2); }
    .st-dot { display: inline-block; width: 12px; height: 12px; margin-right: 12px; border-radius: 50%; background: var(--mona-rise); }
  </style>
  <div id="root" data-composition-id="stage" data-width="1920" data-height="1080">
    <div id="st-render" class="st-tag"><span class="st-dot"></span>En producción · Render</div>
    <div id="st-local" class="st-tag" style="opacity:0"><span class="st-dot" style="background:var(--mona-ink-3)"></span>En local · perfil demo · el mismo código</div>
  </div>
  <script>
    ${TB}
    const tl = gsap.timeline({ paused: true });
    tl.fromTo("#st-render", { opacity: 0 }, { opacity: 1, duration: 0.5 }, 0.2);
    if (T.frames[4]) {
      tl.to("#st-render", { opacity: 0, duration: 0.3 }, T.frames[4].start);
      tl.fromTo("#st-local", { opacity: 0 }, { opacity: 1, duration: 0.4 }, T.frames[4].start + 0.2);
    }
    if (T.frames[9]) tl.to("#st-local", { opacity: 0, duration: 0.4 }, T.frames[9].start);
    window.__timelines["stage"] = tl;
  </script>
</template>
`);

const host = (id, src, track, kind = 'graphics') => `      <div
        id="${id}"
        data-composition-id="${id}"
        data-composition-src="${src}"
        data-start="0"
        data-duration="1"
        data-track-index="${track}"
        data-track-kind="${kind}"
        data-width="1920"
        data-height="1080"
      ></div>`;
const scenes = CLIPS.map((c, k) => [`f0${k + 1}`, `compositions/f0${k + 1}-${c.slice(3)}.html`]).concat([['f09', 'compositions/f09-closing.html']]);
writeFileSync(join(dir, 'index.html'), `<!doctype html>
<html lang="es">
  <head>
    <meta charset="UTF-8" />
    <meta name="viewport" content="width=1920, height=1080" />
    <title>Demo de producto · monA Bank</title>
    <link rel="stylesheet" href="assets/brand/brand.css" />
    <script src="https://cdn.jsdelivr.net/npm/gsap@3.15.0/dist/gsap.min.js"></script>
    <style>
      * { margin: 0; padding: 0; box-sizing: border-box; }
      html, body { width: 1920px; height: 1080px; overflow: hidden; background: var(--mona-ground); }
      #ground { position: absolute; inset: 0; background: var(--mona-ground); }
    </style>
  </head>
  <body>
    <!--
      Vídeo 3 de portfolio (#192): la demo de producto. Lo escribe scenes.mjs; los tiempos, sync-timing.mjs desde
      timing.json. Los clips (clips/, fuera de git) los graba capture.mjs.
    -->
    <div id="root" data-composition-id="main" data-start="0" data-duration="1" data-width="1920" data-height="1080">
      <div id="ground"></div>
${host('stage', 'compositions/stage.html', 1)}
${scenes.map(([id, src]) => host(id, src, 2)).join('\n')}
${host('captions', 'compositions/captions.html', 3, 'captions')}
    </div>
    <script>
      window.__timelines["main"] = gsap.timeline({ paused: true });
    </script>
  </body>
</html>
`);
console.log(`scenes: ${scenes.length} escenas · vídeo de ${total.toFixed(3)} s`);
