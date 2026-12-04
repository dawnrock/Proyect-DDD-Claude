#!/usr/bin/env node
// Voz final de un vídeo de portfolio (#189, #190) grabada por el usuario. <vídeo>/voice-cuts.json dice de dónde sale
// cada fotograma del storyboard:
//  - de una toma única con todos los bloques leídos en orden: `"take"` arriba y `start`/`end` (segundos) en cada
//    fotograma, sin las repeticiones fallidas;
//  - o de una grabación por bloque: `"take"` en el propio fotograma, sin `start`/`end`; el principio y el final se
//    recortan solos donde empieza y acaba la voz.
// El script:
//  1. corta cada bloque con margen (0,15 s delante y 0,35 s detrás de la voz), sin tocar la voz (solo la pasa a mono), y
//     funde el ruido de fondo de esos márgenes: entra mientras empieza la voz y se apaga del
//     todo tras la última palabra, para que las uniones no suenen;
//  2. lleva cada bloque a la misma sonoridad con una ganancia fija, sin compresor ni limitador: −19 LUFS por defecto, o
//     menos si hace falta para que ningún pico real pase de −1 dBTP; y los une con la misma pausa que la voz de borrador;
//  3. escribe <vídeo>/audio/final.wav y <vídeo>/timing.json con el inicio y el final de cada fotograma, y dónde acaba
//     la última palabra de cada uno (`voiceEnd`, antes del fundido; music-drop.mjs lo usa para el golpe de la música).
// Las grabaciones van en <vídeo>/audio/, fuera de git; voice-cuts.json sí se versiona (solo nombres y tiempos). Con
// --cuts se usa otro archivo de cortes del vídeo, por ejemplo voice-cuts-heygen.json para la voz clonada en HeyGen.
//
//   node portfolio/video/final-voice.mjs <vídeo> [--gap 0.35] [--pad-start 0.15] [--pad-end 0.35] [--loudness -19]
//     [--cuts voice-cuts.json]

import { spawnSync } from 'node:child_process';
import { existsSync, mkdtempSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const videosDir = dirname(fileURLToPath(import.meta.url));
const sampleRate = 48000;
// Sin limpieza de la voz (revisado el 01-12-2026): las grabaciones están bien y los pitidos salían en las uniones, del
// ruido de fondo del micro (con tonos de 0,9, 1,1 y 1,6 kHz) que había al principio y al final de cada pista y se
// cortaba de golpe. Ningún filtro sobre la voz: ni siquiera el de graves, que en el bloque 05 convertía un golpe de
// graves en un pico 6 dB más alto. Todo se procesa en coma flotante, así que los picos de las tomas que pasan de 0 dBFS
// no se recortan en ningún paso.
// Pico real máximo de la voz final. Sin limitador: el limitador que había (−2 dBFS) aplastaba de 2 a 7 dB los picos de
// las tomas más fuertes (08 y 14 llegan a +4,3 dBFS) y era la distorsión que se oía.
const maxTruePeak = -1;
// Voz: tramos de 10 ms a menos de 38 dB por debajo de los tramos fuertes del bloque, de 50 ms seguidos o más.
const speechBelowLoud = 38;
const minSpeechSeconds = 0.05;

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

/** Sonoridad integrada (LUFS) y pico real (dBTP) de un archivo. */
function loudnessOf(file) {
  const { stderr } = run('ffmpeg', ['-hide_banner', '-nostats', '-i', file, '-af', 'ebur128=peak=true', '-f', 'null',
    '-']);
  const summary = stderr.slice(stderr.lastIndexOf('Summary'));
  return {
    integrated: Number.parseFloat(summary.match(/I:\s+(-?[\d.]+) LUFS/)[1]),
    truePeak: Number.parseFloat(summary.match(/Peak:\s+(-?[\d.]+|-inf) dBFS/)[1]),
  };
}

const durationOf = (file) =>
  Number.parseFloat(run('ffprobe', ['-v', 'error', '-show_entries', 'format=duration', '-of', 'csv=p=0', file]).stdout.trim());

/**
 * Opciones de decodificación de una grabación. Las de Opus (las notas de voz del chat) se decodifican con libopus, el
 * decodificador de referencia: el propio de ffmpeg mete en estas tomas ráfagas de 20 ms hasta 60 dB por encima de la
 * voz (los «picos saturados», pitidos y distorsiones que se oían en los bloques 04, 05, 07, 08, 11 y 14 y no en el
 * original).
 */
function decoderFor(file) {
  const codec = run('ffprobe', ['-v', 'error', '-select_streams', 'a:0', '-show_entries', 'stream=codec_name', '-of',
    'csv=p=0', file]).stdout.trim();
  return codec === 'opus' ? ['-c:a', 'libopus'] : [];
}

/** Muestras de un archivo, en mono a 48 kHz. */
function samplesOf(file) {
  const result = spawnSync('ffmpeg', ['-v', 'error', ...decoderFor(file), '-i', file, '-ac', '1', '-ar', String(sampleRate), '-f', 'f32le',
    '-'], { maxBuffer: 1 << 30 });
  if (result.status !== 0) fail(`no se pudo leer ${file}\n${result.stderr}`);
  return new Float32Array(result.stdout.buffer, result.stdout.byteOffset, result.stdout.length / 4);
}

/**
 * Dónde empieza y acaba la voz en una grabación de un solo bloque. El umbral es relativo a la propia grabación (no un
 * nivel fijo), así que capta los finales suaves sin confundir el ruido de fondo con voz.
 */
function speechBounds(file) {
  const samples = samplesOf(file);
  const hop = sampleRate / 100;
  const levels = [];
  for (let i = 0; i + hop <= samples.length; i += hop) {
    let sum = 0;
    for (let j = i; j < i + hop; j += 1) sum += samples[j] * samples[j];
    levels.push(10 * Math.log10(sum / hop + 1e-20));
  }
  const loud = [...levels].sort((a, b) => a - b)[Math.floor(levels.length * 0.95)];
  const voiced = levels.map((level) => level > loud - speechBelowLoud);
  const minRun = Math.round(minSpeechSeconds * 100);
  let first = -1;
  let last = -1;
  for (let i = 0; i < voiced.length;) {
    if (!voiced[i]) { i += 1; continue; }
    let j = i;
    while (j < voiced.length && voiced[j]) j += 1;
    if (j - i >= minRun) { if (first < 0) first = i; last = j; }
    i = j;
  }
  if (first < 0) fail(`no se encuentra voz en ${file}`);
  return { start: first / 100, end: last / 100 };
}

const [slug, ...rest] = process.argv.slice(2);
if (!slug) fail('uso: node portfolio/video/final-voice.mjs <vídeo> [--gap 0.35] [--pad-start 0.15] [--pad-end 0.35] [--loudness -19]');
const videoDir = join(videosDir, slug);
const cutsIndex = rest.indexOf('--cuts');
const cutsFile = join(videoDir, cutsIndex >= 0 && rest[cutsIndex + 1] ? rest[cutsIndex + 1] : 'voice-cuts.json');
if (!existsSync(cutsFile)) fail(`no existe ${cutsFile}`);
const cuts = JSON.parse(readFileSync(cutsFile, 'utf8'));
const gap = option(rest, '--gap', 0.35);
const padStart = option(rest, '--pad-start', 0.15);
const padEnd = option(rest, '--pad-end', 0.35);
const loudness = option(rest, '--loudness', -19);


/**
 * Lo mínimo que dura cada fotograma (`video.json` → `frameMinSeconds`, por número de fotograma): un fotograma cuya
 * imagen necesita más tiempo que su frase (un clip grabado de la app) se alarga con silencio tras la voz.
 */
function frameMinimums(dir) {
  const file = join(dir, 'video.json');
  return existsSync(file) ? JSON.parse(readFileSync(file, 'utf8')).frameMinSeconds ?? {} : {};
}

function silenceOf(work, seconds, codec) {
  const file = join(work, `hold-${seconds.toFixed(3)}.wav`);
  run('ffmpeg', ['-v', 'error', '-y', '-f', 'lavfi', '-i', `anullsrc=r=${sampleRate}:cl=mono`, '-t', seconds.toFixed(3),
    '-c:a', codec, file]);
  return file;
}

const minimums = frameMinimums(videoDir);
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
  const blocks = [];
  let at = 0;
  for (const entry of cuts.frames) {
    const take = join(videoDir, 'audio', entry.take ?? cuts.take);
    if (!existsSync(take)) fail(`no está la grabación ${take} del fotograma ${entry.frame}`);
    const bounds = entry.start === undefined ? speechBounds(take) : { start: entry.start, end: entry.end };
    // Margen: la cola de una palabra sigue sonando un poco tras el último tramo de voz.
    const from = Math.max(0, bounds.start - padStart);
    const to = Math.min(durationOf(take), bounds.end + padEnd);
    const cleaned = join(work, `frame-${entry.frame}-clean.wav`);
    const clip = join(work, `frame-${entry.frame}.wav`);
    // El ruido de fondo entra con la voz y se apaga del todo tras la última palabra (0,08 s intactos y un fundido largo).
    const fadeIn = Math.max(0.02, bounds.start - from);
    const tailStart = Math.min(to - from, bounds.end - from + 0.08);
    const fadeOut = Math.max(0.02, to - from - tailStart);
    run('ffmpeg', ['-v', 'error', '-y', '-ss', String(from), '-to', String(to), ...decoderFor(take), '-i', take, '-ac', '1', '-ar',
      String(sampleRate), '-af', `afade=t=in:d=${fadeIn.toFixed(3)}:curve=qsin,`
        + `afade=t=out:st=${tailStart.toFixed(3)}:d=${fadeOut.toFixed(3)}:curve=qsin`, '-c:a', 'pcm_f32le', cleaned]);
    blocks.push({ entry, bounds, cleaned, clip, speechEnd: bounds.end - from, ...loudnessOf(cleaned) });
  }
  // Una sola sonoridad para todos los bloques: la pedida, o la que deja el pico real más alto en −1 dBTP.
  const target = Math.min(loudness, ...blocks.map((b) => maxTruePeak - b.truePeak + b.integrated));
  for (const { entry, bounds, cleaned, clip, speechEnd, integrated, truePeak } of blocks) {
    const gainDb = target - integrated;
    run('ffmpeg', ['-v', 'error', '-y', '-i', cleaned, '-af', `volume=${gainDb.toFixed(2)}dB`, '-c:a', 'pcm_f32le',
      clip]);
    const length = durationOf(clip);
    frames.push({ frame: entry.frame, title: titles[entry.frame] ?? '', start: Number(at.toFixed(3)),
      end: Number((at + length).toFixed(3)), voiceEnd: Number((at + speechEnd).toFixed(3)) });
    const hold = Math.max(0, (minimums[entry.frame] ?? 0) - length - gap);
    at += length + gap + hold;
    parts.push(clip, silence);
    if (hold > 0) parts.push(silenceOf(work, hold, 'pcm_f32le'));
    console.log(`final-voice: fotograma ${entry.frame} · ${length.toFixed(2)} s · ${entry.take ?? cuts.take} `
      + `${bounds.start.toFixed(2)}–${bounds.end.toFixed(2)} s · ganancia ${gainDb.toFixed(1)} dB · pico `
      + `${(truePeak + gainDb).toFixed(1)} dBTP`);
  }
  console.log(`final-voice: sonoridad común ${target.toFixed(1)} LUFS`);
  const list = join(work, 'list.txt');
  writeFileSync(list, parts.map((p) => `file '${p}'`).join('\n'));
  const joined = join(work, 'joined.wav');
  run('ffmpeg', ['-v', 'error', '-y', '-f', 'concat', '-safe', '0', '-i', list, '-c:a', 'pcm_f32le', joined]);
  // Sin limitador: las ganancias ya dejan los picos por debajo de −1 dBTP. 24 bits para no perder resolución.
  const output = join(videoDir, 'audio', 'final.wav');
  run('ffmpeg', ['-v', 'error', '-y', '-i', joined, '-ar', String(sampleRate), '-c:a', 'pcm_s24le', output]);

  const total = Number(durationOf(output).toFixed(3));
  const timing = { source: 'final', voice: 'usuario', gapSeconds: gap, totalSeconds: total, frames };
  writeFileSync(join(videoDir, 'timing.json'), `${JSON.stringify(timing, null, 2)}\n`);
  console.log(`final-voice: ${output} · ${Math.floor(total / 60)}:${String(Math.round(total % 60)).padStart(2, '0')} (${total} s)`);
} finally {
  rmSync(work, { recursive: true, force: true });
}
