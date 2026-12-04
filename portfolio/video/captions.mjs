#!/usr/bin/env node
// Subtítulos incrustados de un vídeo de portfolio (#189, #190), sin transcribir: el texto de cada fotograma ya está en
// <vídeo>/STORYBOARD.md («- voiceover:») y su tiempo en <vídeo>/timing.json. Para cada fotograma:
//  1. parte la frase en tramos por la puntuación («,», «.», «;», «:») y cada tramo en grupos de 6 palabras como mucho;
//  2. busca las pausas de la voz dentro del fotograma (ffmpeg silencedetect sobre <vídeo>/audio/<voz>.wav) y hace
//     coincidir cada corte de puntuación con la pausa más cercana a su posición estimada;
//  3. reparte el tiempo de cada tramo entre sus grupos según sus letras.
// Escribe <vídeo>/captions.json y la escena <vídeo>/compositions/captions.html (un grupo por elemento, editable).
// Los fotogramas de --skip no llevan subtítulo (por ejemplo, el cierre, cuya frase ya está en pantalla).
//
//   node portfolio/video/captions.mjs <vídeo> [--voice draft|final] [--skip 16]

import { spawnSync } from 'node:child_process';
import { existsSync, readFileSync, readdirSync, writeFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const videosDir = dirname(fileURLToPath(import.meta.url));
const maxWords = 6;
const minPause = 0.15;

function fail(message) {
  console.error(`captions: ${message}`);
  process.exit(2);
}

function option(args, name, fallback) {
  const index = args.indexOf(name);
  return index >= 0 && args[index + 1] ? args[index + 1] : fallback;
}

const round = (n) => Number(n.toFixed(3));
const letters = (text) => text.replace(/\s+/g, '').length;
const escapeHtml = (text) => text.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');

function voiceovers(storyboard) {
  const texts = {};
  let frame = null;
  for (const line of storyboard.split('\n')) {
    const heading = line.match(/^##\s+Frame\s+(\d+)\s+[—-]\s+/);
    if (heading) frame = Number(heading[1]);
    const voiceover = line.match(/^- voiceover:\s*(.+)$/);
    if (voiceover && frame !== null) texts[frame] = voiceover[1].trim();
  }
  return texts;
}

/** Pausas (centro, en segundos absolutos) de la voz entre start y end. */
function pausesBetween(audio, start, end) {
  const result = spawnSync('ffmpeg', ['-hide_banner', '-nostats', '-ss', String(start), '-t', String(end - start), '-i', audio,
    '-af', `silencedetect=noise=-35dB:d=${minPause}`, '-f', 'null', '-'], { encoding: 'utf8' });
  const pauses = [];
  let open = null;
  for (const line of result.stderr.split('\n')) {
    const s = line.match(/silence_start: ([\d.]+)/);
    const e = line.match(/silence_end: ([\d.]+)/);
    if (s) open = Number.parseFloat(s[1]);
    if (e && open !== null) {
      const center = start + (open + Number.parseFloat(e[1])) / 2;
      if (center > start + 0.2 && center < end - 0.2) pauses.push(center);
      open = null;
    }
  }
  return pauses;
}

/** Tramos de una frase, cortados tras la puntuación. */
function phrasesOf(text) {
  return text.split(/(?<=[,.;:])\s+/).map((p) => p.trim()).filter(Boolean);
}

// Palabras que no deben cerrar un grupo: se leen con la que les sigue.
const linking = new Set(['a', 'al', 'con', 'de', 'del', 'el', 'en', 'la', 'las', 'le', 'lo', 'los', 'o', 'por', 'que',
  'se', 'su', 'sus', 'un', 'una', 'y']);

/** Grupos de una frase de como mucho maxWords palabras, equilibrados y sin acabar en una palabra de enlace. */
function groupsOf(phrase) {
  const words = phrase.split(/\s+/);
  const count = Math.ceil(words.length / maxWords);
  const size = Math.ceil(words.length / count);
  const groups = [];
  for (let i = 0; i < words.length; i += size) groups.push(words.slice(i, i + size));
  for (let i = 0; i < groups.length - 1; i += 1) {
    while (groups[i].length > 2 && linking.has(groups[i].at(-1).toLowerCase())) groups[i + 1].unshift(groups[i].pop());
  }
  return groups.map((g) => g.join(' '));
}

const [slug, ...rest] = process.argv.slice(2);
if (!slug) fail('uso: node portfolio/video/captions.mjs <vídeo> [--voice draft|final] [--skip 16]');
const videoDir = join(videosDir, slug);
const voice = option(rest, '--voice', 'draft');
const skip = new Set(option(rest, '--skip', '').split(',').filter(Boolean).map(Number));
const audioDir = join(videoDir, 'audio');
const audioName = existsSync(audioDir) ? readdirSync(audioDir).find((f) => f.startsWith(`${voice}.`)) : null;
if (!audioName) fail(`no hay voz en ${audioDir}/${voice}.*`);
const audio = join(audioDir, audioName);
const timing = JSON.parse(readFileSync(join(videoDir, 'timing.json'), 'utf8'));
const texts = voiceovers(readFileSync(join(videoDir, 'STORYBOARD.md'), 'utf8'));

const captions = [];
for (const frame of timing.frames) {
  if (skip.has(frame.frame)) continue;
  const text = texts[frame.frame];
  if (!text) fail(`el fotograma ${frame.frame} no tiene «- voiceover:» en el storyboard`);
  const phrases = phrasesOf(text);
  const total = letters(text);
  const pauses = pausesBetween(audio, frame.start, frame.end);

  // Cortes entre tramos: la posición estimada por letras, llevada a la pausa más cercana que no se haya usado.
  const cuts = [frame.start];
  let done = 0;
  const used = new Set();
  for (let i = 0; i < phrases.length - 1; i += 1) {
    done += letters(phrases[i]);
    const estimate = frame.start + (done / total) * (frame.end - frame.start);
    const candidates = pauses.filter((p) => !used.has(p) && p > cuts.at(-1) + 0.3);
    const nearest = candidates.sort((a, b) => Math.abs(a - estimate) - Math.abs(b - estimate))[0];
    const chosen = nearest !== undefined && Math.abs(nearest - estimate) < 1.5 ? nearest : estimate;
    if (nearest === chosen) used.add(nearest);
    // Siempre en orden: un corte estimado por letras puede caer antes del anterior si este se movió a una pausa
    // (#250: un subtítulo acababa antes de empezar).
    cuts.push(Math.min(Math.max(chosen, cuts.at(-1) + 0.3), frame.end - 0.3));
  }
  cuts.push(frame.end);

  phrases.forEach((phrase, i) => {
    const groups = groupsOf(phrase);
    const phraseLetters = letters(phrase);
    let at = cuts[i];
    for (const group of groups) {
      const length = ((cuts[i + 1] - cuts[i]) * letters(group)) / phraseLetters;
      captions.push({ frame: frame.frame, text: group, start: round(at), end: round(at + length) });
      at += length;
    }
  });
}
// Un subtítulo en el segundo 0 parece que ya estaba: el primero entra un poco después.
if (captions.length > 0 && captions[0].start < 0.15) captions[0].start = 0.15;
captions.forEach((c, i) => { c.id = `cap-${String(i + 1).padStart(3, '0')}`; });
writeFileSync(join(videoDir, 'captions.json'), `${JSON.stringify(captions, null, 2)}\n`);

// La escena de subtítulos: un elemento por grupo, cada uno visible solo en su tramo.
const groups = captions.map((c) => `    <div id="${c.id}" class="cap-group"><span class="cap-text">${escapeHtml(c.text)}</span></div>`).join('\n');
const times = JSON.stringify(captions.map(({ id, start, end }) => [id, start, end]));
const html = `<template>
  <!--
    Subtítulos incrustados del vídeo (#189): se generan con «node portfolio/video/captions.mjs ${slug}» a partir del
    storyboard, timing.json y las pausas de la voz. No se editan a mano: se regeneran cuando cambian la voz o el texto.
  -->
  <style>
    #root { position: absolute; inset: 0; }
    .cap-group { position: absolute; left: 0; right: 0; top: 942px; text-align: center; overflow: visible; opacity: 0; }
    .cap-text {
      display: inline-block; padding: 8px 26px; background: rgba(33, 37, 41, 0.85);
      font-family: var(--mona-text); font-weight: 600; font-size: var(--mona-size-caption); line-height: 1.25; color: var(--mona-ink);
    }
  </style>
  <div id="root" data-composition-id="captions" data-width="1920" data-height="1080">
${groups}
  </div>
  <script>
    const CAPTIONS = ${times};
    const tl = gsap.timeline({ paused: true });
    for (const [id, start, end] of CAPTIONS) {
      const group = "#" + id;
      tl.set(group, { opacity: 1, visibility: "visible" }, start);
      tl.to(group, { opacity: 0, duration: 0.08, ease: "power2.in" }, Math.max(start, end - 0.08));
      tl.set(group, { opacity: 0, visibility: "hidden" }, end);
    }
    window.__timelines["captions"] = tl;
  </script>
</template>
`;
writeFileSync(join(videoDir, 'compositions', 'captions.html'), html);
console.log(`captions: ${captions.length} grupos · voz ${voice} · ${join(videoDir, 'captions.json')}`);
