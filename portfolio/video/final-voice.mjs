#!/usr/bin/env node
// Voz final de un vídeo de portfolio (#189, #190) grabada por el usuario. <vídeo>/voice-cuts.json dice de dónde sale
// cada fotograma del storyboard:
//  - de una toma única con todos los bloques leídos en orden: `"take"` arriba y `start`/`end` (segundos) en cada
//    fotograma, sin las repeticiones fallidas;
//  - o de una grabación por bloque: `"take"` en el propio fotograma, sin `start`/`end`; el principio y el final se
//    recortan solos donde empieza y acaba la voz.
// El script:
//  1. corta cada bloque con margen (0,2 s delante y 0,45 s detrás de la voz) y lo limpia: holgura de 4 dB, mono, sin
//     graves por debajo de 80 Hz ni agudos por encima de 12 kHz, reducción de ruido suave y fundidos cortos;
//  2. lleva cada bloque a la misma sonoridad (−19 LUFS por defecto, algo más baja que los −16 habituales, a petición del
//     usuario) con una ganancia fija, los une con la misma pausa que la voz de borrador y limita los picos a −2 dBFS;
//  3. escribe <vídeo>/audio/final.wav y <vídeo>/timing.json con el inicio y el final de cada fotograma.
// Las grabaciones van en <vídeo>/audio/, fuera de git; voice-cuts.json sí se versiona (solo nombres y tiempos).
//
//   node portfolio/video/final-voice.mjs <vídeo> [--gap 0.35] [--pad-start 0.2] [--pad-end 0.45] [--loudness -19]

import { spawnSync } from 'node:child_process';
import { existsSync, mkdtempSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const videosDir = dirname(fileURLToPath(import.meta.url));
const sampleRate = 48000;
// Limpieza (revisada el 01-12-2026 tras oír pitidos, distorsión y finales cortados): 4 dB de holgura antes de nada
// (algunas grabaciones llegan por encima de 0 dBFS; adeclip repara antes los picos recortados al grabar), filtros de
// graves y agudos, y una reducción de ruido suave. Sin
// puerta de ruido, que se comía los finales de palabra, y sin normalización dinámica, que subía el ruido de las pausas.
const cleanup = 'adeclip,volume=-4dB,highpass=f=80,lowpass=f=12000,afftdn=nr=12:nf=-50:tn=1';

function fail(message) {
  console.error(`final-voice: ${message}`);
  process.exit(2);
}

function run(command, args) {
  const result = spawnSync(command, args, { encoding: 'utf8' });
  if (result.error) fail(`no se pudo ejecutar ${command}: ${result.error.message}`);
  if (result.status !== 0) fail(`${command} terminó con el código ${result.status}\n${result.stderr}`);
  return result;
}

function option(args, name, fallback) {
  const index = args.indexOf(name);
  return index >= 0 && args[index + 1] ? Number.parseFloat(args[index + 1]) : fallback;
}

/** Sonoridad integrada (LUFS) de un archivo. */
function loudnessOf(file) {
  const { stderr } = run('ffmpeg', ['-hide_banner', '-nostats', '-i', file, '-af', 'ebur128', '-f', 'null', '-']);
  const summary = stderr.slice(stderr.lastIndexOf('Summary'));
  return Number.parseFloat(summary.match(/I:\s+(-?[\d.]+) LUFS/)[1]);
}

const durationOf = (file) =>
  Number.parseFloat(run('ffprobe', ['-v', 'error', '-show_entries', 'format=duration', '-of', 'csv=p=0', file]).stdout.trim());

/** Dónde empieza y acaba la voz en una grabación de un solo bloque (silencios de 0,3 s o más a −35 dB). */
function speechBounds(file) {
  const length = durationOf(file);
  const { stderr } = run('ffmpeg', ['-hide_banner', '-nostats', '-i', file, '-af', 'silencedetect=noise=-35dB:d=0.3',
    '-f', 'null', '-']);
  const silences = [];
  let open = null;
  for (const line of stderr.split('\n')) {
    const s = line.match(/silence_start: ([\d.]+)/);
    const e = line.match(/silence_end: ([\d.]+)/);
    if (s) open = Number.parseFloat(s[1]);
    if (e && open !== null) { silences.push([open, Number.parseFloat(e[1])]); open = null; }
  }
  if (open !== null) silences.push([open, length]);
  const leading = silences.find(([from]) => from < 0.05);
  const trailing = silences.find(([, to]) => to > length - 0.05);
  return { start: leading ? leading[1] : 0, end: trailing ? trailing[0] : length };
}

const [slug, ...rest] = process.argv.slice(2);
if (!slug) fail('uso: node portfolio/video/final-voice.mjs <vídeo> [--gap 0.35] [--pad-start 0.2] [--pad-end 0.45] [--loudness -19]');
const videoDir = join(videosDir, slug);
const cutsFile = join(videoDir, 'voice-cuts.json');
if (!existsSync(cutsFile)) fail(`no existe ${cutsFile}`);
const cuts = JSON.parse(readFileSync(cutsFile, 'utf8'));
const gap = option(rest, '--gap', 0.35);
const padStart = option(rest, '--pad-start', 0.2);
const padEnd = option(rest, '--pad-end', 0.45);
const loudness = option(rest, '--loudness', -19);

const titles = Object.fromEntries(
  JSON.parse(readFileSync(join(videoDir, 'timing.json'), 'utf8')).frames.map((f) => [f.frame, f.title]),
);
const work = mkdtempSync(join(tmpdir(), 'final-voice-'));
try {
  const silence = join(work, 'gap.wav');
  run('ffmpeg', ['-v', 'error', '-y', '-f', 'lavfi', '-i', `anullsrc=r=${sampleRate}:cl=mono`, '-t', String(gap),
    '-c:a', 'pcm_f32le', silence]);
  const parts = [];
  const frames = [];
  let at = 0;
  for (const entry of cuts.frames) {
    const take = join(videoDir, 'audio', entry.take ?? cuts.take);
    if (!existsSync(take)) fail(`no está la grabación ${take} del fotograma ${entry.frame}`);
    const bounds = entry.start === undefined ? speechBounds(take) : { start: entry.start, end: entry.end };
    // Margen generoso: la cola de una palabra puede seguir 0,3 s por debajo del umbral de detección.
    const from = Math.max(0, bounds.start - padStart);
    const to = Math.min(durationOf(take), bounds.end + padEnd);
    const cleaned = join(work, `frame-${entry.frame}-clean.wav`);
    const clip = join(work, `frame-${entry.frame}.wav`);
    const fadeOut = Math.max(0, to - from - 0.15);
    run('ffmpeg', ['-v', 'error', '-y', '-ss', String(from), '-to', String(to), '-i', take, '-ac', '1', '-ar',
      String(sampleRate), '-af', `${cleanup},afade=t=in:d=0.06,afade=t=out:st=${fadeOut}:d=0.15`, '-c:a', 'pcm_f32le',
      cleaned]);
    // Cada bloque a la misma sonoridad con una ganancia fija (sin compresión), en coma flotante para no saturar.
    const measured = loudnessOf(cleaned);
    run('ffmpeg', ['-v', 'error', '-y', '-i', cleaned, '-af', `volume=${(loudness - measured).toFixed(2)}dB`, '-c:a',
      'pcm_f32le', clip]);
    const length = durationOf(clip);
    frames.push({ frame: entry.frame, title: titles[entry.frame] ?? '', start: Number(at.toFixed(3)),
      end: Number((at + length).toFixed(3)) });
    at += length + gap;
    parts.push(clip, silence);
    console.log(`final-voice: fotograma ${entry.frame} · ${length.toFixed(2)} s · ${entry.take ?? cuts.take} `
      + `${bounds.start.toFixed(2)}–${bounds.end.toFixed(2)} s`);
  }
  const list = join(work, 'list.txt');
  writeFileSync(list, parts.map((p) => `file '${p}'`).join('\n'));
  const joined = join(work, 'joined.wav');
  run('ffmpeg', ['-v', 'error', '-y', '-f', 'concat', '-safe', '0', '-i', list, '-c:a', 'pcm_f32le', joined]);
  // Solo un limitador para los picos (−2 dBFS); la sonoridad ya la fija cada bloque.
  const output = join(videoDir, 'audio', 'final.wav');
  run('ffmpeg', ['-v', 'error', '-y', '-i', joined, '-af', 'alimiter=limit=0.79:attack=5:release=60:level=false', '-ar',
    String(sampleRate), '-c:a', 'pcm_s16le', output]);

  const total = Number(durationOf(output).toFixed(3));
  const timing = { source: 'final', voice: 'usuario', gapSeconds: gap, totalSeconds: total, frames };
  writeFileSync(join(videoDir, 'timing.json'), `${JSON.stringify(timing, null, 2)}\n`);
  console.log(`final-voice: ${output} · ${Math.floor(total / 60)}:${String(Math.round(total % 60)).padStart(2, '0')} (${total} s)`);
} finally {
  rmSync(work, { recursive: true, force: true });
}
