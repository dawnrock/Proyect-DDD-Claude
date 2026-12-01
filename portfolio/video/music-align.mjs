#!/usr/bin/env node
// Música de fondo de un vídeo de portfolio (#189, #190) a partir de un tema ya hecho. <vídeo>/video.json dice qué
// tema es (`music.source`, en <vídeo>/audio/, fuera de git), en qué segundo del tema está su golpe (`music.drop`) y
// su origen y licencia (`music.credit`, `music.license`). El script coloca el tema para que el golpe caiga donde dice
// music-drop.mjs (por defecto, justo al acabar la frase final): delante va silencio, el tema entra con un fundido corto y al final se desvanece
// con el vídeo. Escribe <vídeo>/audio/music.wav, que render.mjs mezcla bajo la voz.
//
//   node portfolio/video/music-align.mjs <vídeo> [--fade-in 2] [--fade-out 3]

import { spawnSync } from 'node:child_process';
import { existsSync, readFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { dropTime } from './music-drop.mjs';

const videosDir = dirname(fileURLToPath(import.meta.url));

function fail(message) {
  console.error(`music-align: ${message}`);
  process.exit(2);
}

function option(args, name, fallback) {
  const index = args.indexOf(name);
  return index >= 0 && args[index + 1] ? Number.parseFloat(args[index + 1]) : fallback;
}

const [slug, ...rest] = process.argv.slice(2);
if (!slug) fail('uso: node portfolio/video/music-align.mjs <vídeo> [--fade-in 2] [--fade-out 3]');
const videoDir = join(videosDir, slug);
const settings = JSON.parse(readFileSync(join(videoDir, 'video.json'), 'utf8'));
if (!settings.music) fail('video.json no tiene «music» (source, drop)');
const source = join(videoDir, 'audio', settings.music.source);
if (!existsSync(source)) fail(`no está el tema ${source} (va en audio/, fuera de git)`);
const fadeIn = option(rest, '--fade-in', 2);
const fadeOut = option(rest, '--fade-out', 3);

const timing = JSON.parse(readFileSync(join(videoDir, 'timing.json'), 'utf8'));
const dropAt = dropTime(timing, settings.music);
const index = readFileSync(join(videoDir, 'index.html'), 'utf8');
const total = Number.parseFloat(index.match(/id="root"[^>]*data-duration="([\d.]+)"/s)[1]);
const offset = dropAt - settings.music.drop;

// Silencio delante (o recorte si el golpe del tema llega más tarde que el del vídeo), fundidos y duración del vídeo.
const lead = Math.max(0, offset);
const skip = Math.max(0, -offset);
const filters = [
  `atrim=start=${skip}`, 'asetpts=PTS-STARTPTS', `afade=t=in:d=${fadeIn}`, `adelay=${Math.round(lead * 1000)}:all=1`,
  `apad`, `atrim=end=${total}`, `afade=t=out:st=${(total - fadeOut).toFixed(3)}:d=${fadeOut}`,
];
// Antes del golpe, la música se nivela (loudnorm con un rango de sonoridad estrecho) para que sus partes tranquilas se oigan
// bajo la voz; el golpe y lo que sigue quedan como están, así el contraste se mantiene.
const split = Math.max(0, dropAt - 0.5);
const graph = [
  `[0:a]${filters.join(',')},asplit=2[a][b]`,
  `[a]atrim=end=${split},asetpts=PTS-STARTPTS,loudnorm=I=-16:LRA=3:TP=-2[pre]`,
  `[b]atrim=start=${split},asetpts=PTS-STARTPTS[post]`,
  '[pre][post]concat=n=2:v=0:a=1[music]',
].join(';');
const output = join(videoDir, 'audio', 'music.wav');
const result = spawnSync('ffmpeg', ['-v', 'error', '-y', '-i', source, '-filter_complex', graph, '-map', '[music]',
  '-ar', '48000', '-ac', '2', output], { encoding: 'utf8' });
if (result.status !== 0) fail(`ffmpeg terminó con el código ${result.status}\n${result.stderr}`);
console.log(`music-align: ${output} · entra en ${lead.toFixed(2)} s · golpe del tema (${settings.music.drop} s) en `
  + `${dropAt} s · vídeo de ${total} s`);
