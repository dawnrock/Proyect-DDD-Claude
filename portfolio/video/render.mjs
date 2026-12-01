#!/usr/bin/env node
// Render reproducible de los vídeos de portfolio (#189, #190). Copia el kit de marca de _shared/ (fuentes y logos de
// src/main/resources/static/) a <vídeo>/assets/brand/, renderiza la composición con el CLI de HyperFrames, añade la voz
// de <vídeo>/audio/ si existe e informa de la duración con ffprobe. Sin tope: solo avisa si el vídeo pasa de la
// duración habitual que declara su video.json. Requisitos: las skills de HyperFrames instaladas en la sesión
// (portfolio/video/README.md), Node 22 y ffmpeg/ffprobe. Funciona desde cualquier directorio.
//
//   node portfolio/video/render.mjs <vídeo> --prepare   solo copia el kit de marca (para previsualizar)
//   node portfolio/video/render.mjs <vídeo> --draft     render rápido con la voz de borrador (audio/draft.*)
//   node portfolio/video/render.mjs <vídeo> --final     render de entrega con la voz final (audio/final.*)
//
// HYPERFRAMES_CLI=/ruta/a/plugin-cli.mjs cambia el lanzador del CLI.

import { spawnSync } from 'node:child_process';
import { copyFileSync, existsSync, mkdirSync, readFileSync, readdirSync, renameSync, rmSync } from 'node:fs';
import { homedir } from 'node:os';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { dropTime } from './music-drop.mjs';

const videosDir = dirname(fileURLToPath(import.meta.url));
const root = join(videosDir, '..', '..');
const cli = process.env.HYPERFRAMES_CLI ?? join(homedir(), '.claude', 'skills', 'hyperframes', 'scripts', 'plugin-cli.mjs');
const modes = { '--prepare': null, '--draft': 'draft', '--final': 'delivery' };
const voiceExtensions = ['.wav', '.m4a', '.mp3'];

function fail(message) {
  console.error(`render: ${message}`);
  process.exit(2);
}

function run(command, args, options = {}) {
  const result = spawnSync(command, args, { stdio: 'inherit', ...options });
  if (result.error) fail(`no se pudo ejecutar ${command}: ${result.error.message}`);
  if (result.status !== 0) fail(`${command} terminó con el código ${result.status}`);
}

function prepareBrand(videoDir) {
  const manifest = JSON.parse(readFileSync(join(videosDir, '_shared', 'assets.json'), 'utf8'));
  for (const [target, source] of Object.entries(manifest.files)) {
    const from = join(root, source);
    if (!existsSync(from)) fail(`falta ${source}, que pide _shared/assets.json`);
    const to = join(videoDir, 'assets', 'brand', target);
    mkdirSync(dirname(to), { recursive: true });
    copyFileSync(from, to);
  }
  console.log(`render: kit de marca copiado en ${join(videoDir, 'assets', 'brand')}`);
}

function voiceFor(videoDir, name) {
  const audioDir = join(videoDir, 'audio');
  if (!existsSync(audioDir)) return null;
  const file = readdirSync(audioDir).find((f) => voiceExtensions.some((ext) => f === `${name}${ext}`));
  return file ? join(audioDir, file) : null;
}

function durationOf(file) {
  const result = spawnSync('ffprobe', ['-v', 'error', '-show_entries', 'format=duration', '-of', 'csv=p=0', file], {
    encoding: 'utf8',
  });
  if (result.status !== 0) fail(`ffprobe no pudo leer ${file}`);
  return Number.parseFloat(result.stdout.trim());
}

function sizeOf(file) {
  const result = spawnSync(
    'ffprobe',
    ['-v', 'error', '-select_streams', 'v:0', '-show_entries', 'stream=width,height', '-of', 'csv=p=0:s=x', file],
    { encoding: 'utf8' },
  );
  return result.stdout.trim();
}

function minutes(seconds) {
  const whole = Math.round(seconds);
  return `${Math.floor(whole / 60)}:${String(whole % 60).padStart(2, '0')}`;
}

const [slug, mode] = process.argv.slice(2);
if (!slug || !(mode in modes)) fail('uso: node portfolio/video/render.mjs <vídeo> --prepare|--draft|--final');
const videoDir = join(videosDir, slug);
if (!existsSync(join(videoDir, 'index.html'))) fail(`no existe ${join(videoDir, 'index.html')}`);
const settings = existsSync(join(videoDir, 'video.json'))
  ? JSON.parse(readFileSync(join(videoDir, 'video.json'), 'utf8'))
  : {};

prepareBrand(videoDir);
if (mode === '--prepare') process.exit(0);

if (!existsSync(cli)) {
  fail(`no está el CLI de HyperFrames en ${cli}; instala las skills: npx skills add heygen-com/hyperframes -g -y -a claude-code`);
}

const kind = mode.slice(2);
const rendersDir = join(videoDir, 'renders');
mkdirSync(rendersDir, { recursive: true });
const silent = join(rendersDir, `${slug}-${kind}-silent.mp4`);
const output = join(rendersDir, `${slug}-${kind}.mp4`);
rmSync(silent, { force: true });
rmSync(output, { force: true });

run(process.execPath, [cli, 'render', '.', '--quality', modes[mode], '--output', silent, '--quiet'], { cwd: videoDir });

const voice = voiceFor(videoDir, kind);
const music = join(videoDir, 'audio', 'music.wav');
if (voice && existsSync(music)) {
  // Voz y música (music-align.mjs). La música va baja y se aparta cuando habla la voz (sidechain); en el golpe
  // (music-drop.mjs: por defecto, al acabar la frase final) sube a primer plano. La mezcla se lleva a −18 LUFS con una
  // ganancia fija, sin limitador ni normalización dinámica, que aplastaban los picos de la voz; si hace falta, queda
  // más baja para que ningún pico real pase de −1 dBTP.
  const timing = JSON.parse(readFileSync(join(videoDir, 'timing.json'), 'utf8'));
  const drop = dropTime(timing, settings.music);
  const gain = `0.44+0.16*min(max((t-${drop})/0.2\\,0)\\,1)`;
  const graph = [
    '[1:a]aformat=sample_rates=48000:channel_layouts=stereo,apad,asplit=2[voice][key]',
    `[2:a]aformat=sample_rates=48000:channel_layouts=stereo,volume='${gain}':eval=frame[bed]`,
    '[bed][key]sidechaincompress=threshold=0.04:ratio=5:attack=20:release=400[ducked]',
    '[voice][ducked]amix=inputs=2:normalize=0:duration=shortest[mix]',
  ].join(';');
  const mixed = join(rendersDir, `${slug}-${kind}-mix.wav`);
  run('ffmpeg', ['-v', 'error', '-y', '-i', voice, '-i', music, '-filter_complex', graph.replaceAll('[1:a]', '[0:a]')
    .replaceAll('[2:a]', '[1:a]'), '-map', '[mix]', '-t', String(durationOf(silent)), '-c:a', 'pcm_f32le', mixed]);
  const { stderr } = spawnSync('ffmpeg', ['-hide_banner', '-nostats', '-i', mixed, '-af', 'ebur128=peak=true', '-f',
    'null', '-'], { encoding: 'utf8' });
  const summary = stderr.slice(stderr.lastIndexOf('Summary'));
  const integrated = Number.parseFloat(summary.match(/I:\s+(-?[\d.]+) LUFS/)[1]);
  const truePeak = Number.parseFloat(summary.match(/Peak:\s+(-?[\d.]+) dBFS/)[1]);
  const gainDb = Math.min(-18 - integrated, -1 - truePeak);
  run('ffmpeg', ['-v', 'error', '-y', '-i', silent, '-i', mixed, '-map', '0:v', '-map', '1:a', '-c:v', 'copy',
    '-af', `volume=${gainDb.toFixed(2)}dB`, '-c:a', 'aac', '-b:a', '192k', '-ar', '48000', '-t',
    String(durationOf(silent)), output]);
  rmSync(silent);
  rmSync(mixed);
  console.log(`render: voz y música, golpe en ${drop} s · mezcla a ${(integrated + gainDb).toFixed(1)} LUFS, pico `
    + `${(truePeak + gainDb).toFixed(1)} dBTP`);
} else if (voice) {
  // La voz entra al final, sin recodificar el vídeo; el vídeo manda en la duración.
  run('ffmpeg', ['-v', 'error', '-y', '-i', silent, '-i', voice, '-map', '0:v', '-map', '1:a', '-c:v', 'copy',
    '-c:a', 'aac', '-b:a', '192k', '-t', String(durationOf(silent)), output]);
  rmSync(silent);
} else {
  renameSync(silent, output);
  console.log(`render: sin voz (no hay audio/${kind}.wav|.m4a|.mp3)`);
}

const length = durationOf(output);
console.log(`render: ${output}`);
console.log(`render: ${sizeOf(output)} · duración ${minutes(length)} (${length.toFixed(2)} s)`);
const usual = settings.usualLengthSeconds;
if (usual && length > usual) {
  console.warn(`render: aviso, pasa de la duración habitual de este vídeo (${minutes(usual)}); revisa el ritmo del guion`);
}
