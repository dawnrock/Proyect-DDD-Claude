#!/usr/bin/env node
// Lleva los tiempos de <vídeo>/timing.json (voz de borrador o final) a la composición (#189, #190):
//  - en index.html, el data-start y el data-duration de cada escena de fotograma (id f01, f02…), de la escena base
//    (id stage), de los subtítulos (id captions) y la duración del vídeo (#root), que termina `hold` segundos después
//    de la última palabra;
//  - en cada archivo de compositions/, el bloque entre «/* timing:begin */» y «/* timing:end */», que pasa a ser
//    `const T = {…}` con el inicio y el final de cada fotograma, para las escenas que se animan con esos tiempos.
// Así, al cambiar la voz, todo el vídeo se resincroniza sin tocar las escenas a mano.
//
//   node portfolio/video/sync-timing.mjs <vídeo> [--hold 3]

import { existsSync, readFileSync, readdirSync, writeFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const videosDir = dirname(fileURLToPath(import.meta.url));

function fail(message) {
  console.error(`sync-timing: ${message}`);
  process.exit(2);
}

function setAttribute(html, id, name, value) {
  const tag = new RegExp(`(<[^>]*\\bid="${id}"[^>]*>)`, 's');
  const match = html.match(tag);
  if (!match) fail(`index.html no tiene ningún elemento con id="${id}"`);
  const attribute = new RegExp(`\\b${name}="[^"]*"`);
  if (!attribute.test(match[1])) fail(`el elemento #${id} de index.html no tiene ${name}`);
  return html.replace(match[1], match[1].replace(attribute, `${name}="${value}"`));
}

const round = (n) => Number(n.toFixed(3));

const [slug, ...rest] = process.argv.slice(2);
if (!slug) fail('uso: node portfolio/video/sync-timing.mjs <vídeo> [--hold 3]');
const videoDir = join(videosDir, slug);
const timingFile = join(videoDir, 'timing.json');
if (!existsSync(timingFile)) fail(`no existe ${timingFile}; genera la voz antes (draft-voice.mjs)`);
const holdIndex = rest.indexOf('--hold');
const hold = holdIndex >= 0 ? Number.parseFloat(rest[holdIndex + 1]) : 3;

const timing = JSON.parse(readFileSync(timingFile, 'utf8'));
const frames = timing.frames;
const total = round(frames.at(-1).end + hold);

let index = readFileSync(join(videoDir, 'index.html'), 'utf8');
index = setAttribute(index, 'root', 'data-duration', total);
for (const id of ['stage', 'captions']) {
  if (index.includes(`id="${id}"`)) index = setAttribute(index, id, 'data-duration', total);
}
frames.forEach((frame, i) => {
  const id = `f${String(frame.frame).padStart(2, '0')}`;
  const end = i + 1 < frames.length ? frames[i + 1].start : total;
  index = setAttribute(index, id, 'data-start', round(frame.start));
  index = setAttribute(index, id, 'data-duration', round(end - frame.start));
});
writeFileSync(join(videoDir, 'index.html'), index);

const constants = { total, frames: {} };
for (const frame of frames) constants.frames[frame.frame] = { start: round(frame.start), end: round(frame.end) };
const block = `/* timing:begin */ const T = ${JSON.stringify(constants)}; /* timing:end */`;
const compositionsDir = join(videoDir, 'compositions');
let updated = 0;
for (const file of existsSync(compositionsDir) ? readdirSync(compositionsDir) : []) {
  if (!file.endsWith('.html')) continue;
  const path = join(compositionsDir, file);
  const source = readFileSync(path, 'utf8');
  const next = source.replace(/\/\* timing:begin \*\/.*?\/\* timing:end \*\//s, block);
  if (next !== source) {
    writeFileSync(path, next);
    updated += 1;
  }
}
console.log(`sync-timing: ${frames.length} fotogramas · vídeo de ${total} s · ${updated} escenas con tiempos`);
