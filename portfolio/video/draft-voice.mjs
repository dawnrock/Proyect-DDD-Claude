#!/usr/bin/env node
// Voz de borrador de un vídeo de portfolio (#189, #190): lee la narración de cada fotograma de <vídeo>/STORYBOARD.md
// (la línea «- voiceover:»), la sintetiza con Kokoro en local (`hyperframes tts`, voz española ef_dora), une los
// fotogramas con una pausa corta en <vídeo>/audio/draft.wav (fuera de git) y escribe <vídeo>/timing.json con el
// inicio y el final de cada fotograma, que usa la composición. Solo sirve para medir tiempos y oír el guion: la voz
// de borrador nunca llega al vídeo publicado. Requisitos: las skills de HyperFrames, `pip install kokoro-onnx
// soundfile` y ffmpeg/ffprobe (portfolio/video/README.md).
//
//   node portfolio/video/draft-voice.mjs <vídeo> [--voice ef_dora] [--speed 1.0] [--gap 0.35]

import { spawnSync } from 'node:child_process';
import { existsSync, mkdirSync, mkdtempSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { homedir, tmpdir } from 'node:os';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const videosDir = dirname(fileURLToPath(import.meta.url));
const cli = process.env.HYPERFRAMES_CLI ?? join(homedir(), '.claude', 'skills', 'hyperframes', 'scripts', 'plugin-cli.mjs');
const sampleRate = 24000;

function fail(message) {
  console.error(`draft-voice: ${message}`);
  process.exit(2);
}

function run(command, args, options = {}) {
  const result = spawnSync(command, args, { encoding: 'utf8', ...options });
  if (result.error) fail(`no se pudo ejecutar ${command}: ${result.error.message}`);
  if (result.status !== 0) fail(`${command} terminó con el código ${result.status}\n${result.stderr ?? ''}`);
  return result.stdout;
}

function option(args, name, fallback) {
  const index = args.indexOf(name);
  return index >= 0 && args[index + 1] ? args[index + 1] : fallback;
}

function durationOf(file) {
  return Number.parseFloat(
    run('ffprobe', ['-v', 'error', '-show_entries', 'format=duration', '-of', 'csv=p=0', file]).trim(),
  );
}

/** Los fotogramas del storyboard: «## Frame N — Título» y su línea «- voiceover: …». */
function framesOf(storyboard) {
  const frames = [];
  for (const line of storyboard.split('\n')) {
    const heading = line.match(/^##\s+Frame\s+(\d+)\s+[—-]\s+(.+)$/);
    if (heading) frames.push({ frame: Number(heading[1]), title: heading[2].trim(), text: null });
    const voiceover = line.match(/^- voiceover:\s*(.+)$/);
    if (voiceover && frames.length > 0) frames.at(-1).text = voiceover[1].trim();
  }
  const silent = frames.filter((f) => !f.text);
  if (frames.length === 0) fail('el storyboard no tiene fotogramas («## Frame N — Título»)');
  if (silent.length > 0) fail(`fotogramas sin «- voiceover:»: ${silent.map((f) => f.frame).join(', ')}`);
  return frames;
}

const [slug, ...rest] = process.argv.slice(2);
if (!slug) fail('uso: node portfolio/video/draft-voice.mjs <vídeo> [--voice ef_dora] [--speed 1.0] [--gap 0.35]');
const videoDir = join(videosDir, slug);
const storyboardFile = join(videoDir, 'STORYBOARD.md');
if (!existsSync(storyboardFile)) fail(`no existe ${storyboardFile}`);
if (!existsSync(cli)) fail(`no está el CLI de HyperFrames en ${cli}; instala las skills (portfolio/video/README.md)`);
const voice = option(rest, '--voice', 'ef_dora');
const speed = option(rest, '--speed', '1.0');
const gap = Number.parseFloat(option(rest, '--gap', '0.35'));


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

const frames = framesOf(readFileSync(storyboardFile, 'utf8'));
const minimums = frameMinimums(videoDir);
const work = mkdtempSync(join(tmpdir(), 'draft-voice-'));
try {
  const silence = join(work, 'gap.wav');
  run('ffmpeg', ['-v', 'error', '-y', '-f', 'lavfi', '-i', `anullsrc=r=${sampleRate}:cl=mono`, '-t', String(gap),
    '-c:a', 'pcm_s16le', silence]);
  const parts = [];
  let start = 0;
  for (const frame of frames) {
    const textFile = join(work, `frame-${frame.frame}.txt`);
    const raw = join(work, `frame-${frame.frame}-raw.wav`);
    const clip = join(work, `frame-${frame.frame}.wav`);
    writeFileSync(textFile, frame.text);
    run(process.execPath, [cli, 'tts', '--text-file', textFile, '--voice', voice, '--speed', speed, '--output', raw],
      { cwd: work });
    run('ffmpeg', ['-v', 'error', '-y', '-i', raw, '-ar', String(sampleRate), '-ac', '1', '-c:a', 'pcm_s16le', clip]);
    const duration = durationOf(clip);
    frame.start = Number(start.toFixed(3));
    frame.end = Number((start + duration).toFixed(3));
    frame.words = frame.text.split(/\s+/).length;
    const hold = Math.max(0, (minimums[frame.frame] ?? 0) - duration - gap);
    start += duration + gap + hold;
    parts.push(clip, silence);
    if (hold > 0) parts.push(silenceOf(work, hold, 'pcm_s16le'));
    console.log(`draft-voice: fotograma ${frame.frame} · ${frame.title} · ${duration.toFixed(2)} s`);
  }
  const list = join(work, 'list.txt');
  writeFileSync(list, parts.map((p) => `file '${p}'`).join('\n'));
  const output = join(videoDir, 'audio', 'draft.wav');
  mkdirSync(dirname(output), { recursive: true });
  run('ffmpeg', ['-v', 'error', '-y', '-f', 'concat', '-safe', '0', '-i', list, '-c:a', 'pcm_s16le', output]);

  const total = Number(durationOf(output).toFixed(3));
  const timing = {
    source: 'draft',
    voice: `Kokoro ${voice}`,
    speed: Number(speed),
    gapSeconds: gap,
    totalSeconds: total,
    frames: frames.map(({ frame, title, start: s, end, words }) => ({ frame, title, start: s, end, words })),
  };
  writeFileSync(join(videoDir, 'timing.json'), `${JSON.stringify(timing, null, 2)}\n`);
  const minutes = `${Math.floor(total / 60)}:${String(Math.round(total % 60)).padStart(2, '0')}`;
  console.log(`draft-voice: ${output} · ${minutes} (${total} s) · ${join(videoDir, 'timing.json')}`);
} finally {
  rmSync(work, { recursive: true, force: true });
}
