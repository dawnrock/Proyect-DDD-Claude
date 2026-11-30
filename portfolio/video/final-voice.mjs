#!/usr/bin/env node
// Voz final de un vídeo de portfolio (#189, #190) a partir de una sola toma grabada por el usuario. La toma tiene los
// bloques del storyboard leídos en orden con una pausa entre ellos; <vídeo>/voice-cuts.json dice, para cada
// fotograma, en qué segundo de la toma empieza y acaba su bloque (sin las repeticiones fallidas). El script:
//  1. corta cada bloque (con un margen corto), lo pasa a mono, quita graves por debajo de 80 Hz y ruido de fondo
//     suave, y le pone fundidos de entrada y salida de 30 ms;
//  2. une los bloques con la misma pausa que la voz de borrador y normaliza el volumen (−19 LUFS por defecto;
//     el usuario lo pidió algo más bajo que los −16 habituales, el 30-11-2026);
//  3. escribe <vídeo>/audio/final.wav (fuera de git) y <vídeo>/timing.json con el inicio y el final de cada fotograma.
// La toma original no se versiona; voice-cuts.json sí (solo son tiempos).
//
//   node portfolio/video/final-voice.mjs <vídeo> [--gap 0.35] [--pad 0.12] [--loudness -19]

import { spawnSync } from 'node:child_process';
import { existsSync, mkdtempSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const videosDir = dirname(fileURLToPath(import.meta.url));
const sampleRate = 48000;

function fail(message) {
  console.error(`final-voice: ${message}`);
  process.exit(2);
}

function run(command, args) {
  const result = spawnSync(command, args, { encoding: 'utf8' });
  if (result.error) fail(`no se pudo ejecutar ${command}: ${result.error.message}`);
  if (result.status !== 0) fail(`${command} terminó con el código ${result.status}\n${result.stderr}`);
  return result.stdout;
}

function option(args, name, fallback) {
  const index = args.indexOf(name);
  return index >= 0 && args[index + 1] ? Number.parseFloat(args[index + 1]) : fallback;
}

const durationOf = (file) =>
  Number.parseFloat(run('ffprobe', ['-v', 'error', '-show_entries', 'format=duration', '-of', 'csv=p=0', file]).trim());

const [slug, ...rest] = process.argv.slice(2);
if (!slug) fail('uso: node portfolio/video/final-voice.mjs <vídeo> [--gap 0.35] [--pad 0.12] [--loudness -19]');
const videoDir = join(videosDir, slug);
const cutsFile = join(videoDir, 'voice-cuts.json');
if (!existsSync(cutsFile)) fail(`no existe ${cutsFile}`);
const cuts = JSON.parse(readFileSync(cutsFile, 'utf8'));
const take = join(videoDir, 'audio', cuts.take);
if (!existsSync(take)) fail(`no está la toma ${take} (va en audio/, fuera de git)`);
const gap = option(rest, '--gap', 0.35);
const pad = option(rest, '--pad', 0.12);
const loudness = option(rest, '--loudness', -19);
const takeLength = durationOf(take);

const titles = Object.fromEntries(
  JSON.parse(readFileSync(join(videoDir, 'timing.json'), 'utf8')).frames.map((f) => [f.frame, f.title]),
);
const work = mkdtempSync(join(tmpdir(), 'final-voice-'));
try {
  const silence = join(work, 'gap.wav');
  run('ffmpeg', ['-v', 'error', '-y', '-f', 'lavfi', '-i', `anullsrc=r=${sampleRate}:cl=mono`, '-t', String(gap),
    '-c:a', 'pcm_s16le', silence]);
  const parts = [];
  const frames = [];
  let at = 0;
  for (const { frame, start, end } of cuts.frames) {
    const from = Math.max(0, start - pad);
    const to = Math.min(takeLength, end + pad);
    const clip = join(work, `frame-${frame}.wav`);
    const fadeOut = Math.max(0, to - from - 0.03);
    run('ffmpeg', ['-v', 'error', '-y', '-ss', String(from), '-to', String(to), '-i', take, '-ac', '1', '-ar',
      String(sampleRate), '-af', `highpass=f=80,afftdn=nf=-25,afade=t=in:d=0.03,afade=t=out:st=${fadeOut}:d=0.03`,
      '-c:a', 'pcm_s16le', clip]);
    const length = durationOf(clip);
    frames.push({ frame, title: titles[frame] ?? '', start: Number(at.toFixed(3)), end: Number((at + length).toFixed(3)) });
    at += length + gap;
    parts.push(clip, silence);
    console.log(`final-voice: fotograma ${frame} · ${length.toFixed(2)} s (toma ${start}–${end} s)`);
  }
  const list = join(work, 'list.txt');
  writeFileSync(list, parts.map((p) => `file '${p}'`).join('\n'));
  const joined = join(work, 'joined.wav');
  run('ffmpeg', ['-v', 'error', '-y', '-f', 'concat', '-safe', '0', '-i', list, '-c:a', 'pcm_s16le', joined]);
  const output = join(videoDir, 'audio', 'final.wav');
  run('ffmpeg', ['-v', 'error', '-y', '-i', joined, '-af', `loudnorm=I=${loudness}:TP=-2:LRA=11`, '-ar', String(sampleRate),
    '-c:a', 'pcm_s16le', output]);

  const total = Number(durationOf(output).toFixed(3));
  const timing = { source: 'final', voice: 'usuario', gapSeconds: gap, totalSeconds: total, frames };
  writeFileSync(join(videoDir, 'timing.json'), `${JSON.stringify(timing, null, 2)}\n`);
  console.log(`final-voice: ${output} · ${Math.floor(total / 60)}:${String(Math.round(total % 60)).padStart(2, '0')} (${total} s)`);
} finally {
  rmSync(work, { recursive: true, force: true });
}
