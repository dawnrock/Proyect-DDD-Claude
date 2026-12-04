#!/usr/bin/env node
// Voz final de un vídeo de portfolio (#189) con la voz del avatar de HeyGen del usuario (decisión del 02-12-2026).
// La síntesis la pide Claude con el MCP de HeyGen (`create_speech`, una sola llamada por vídeo, con marcas de tiempo
// por palabra); este script prepara el texto y corta el resultado:
//
//   node portfolio/video/heygen-voice.mjs <vídeo> --text
//     Escribe el texto que hay que sintetizar: la narración de cada fotograma de <vídeo>/STORYBOARD.md («- voiceover:»),
//     un párrafo por fotograma, con las palabras que la voz pronuncia mal escritas como se dicen (`video.json` →
//     `spoken`, más las comunes de la serie). Los subtítulos siguen saliendo del storyboard, con su ortografía.
//
//   node portfolio/video/heygen-voice.mjs <vídeo> --split <respuesta.json>
//     Lee la respuesta de `create_speech` (audio_url y original_words), descarga el audio a <vídeo>/audio/heygen/full.wav,
//     comprueba que tiene tantas palabras como el texto, corta un archivo por fotograma (audio/heygen/NN.wav) a mitad
//     de la pausa entre fotogramas y escribe <vídeo>/voice-cuts-heygen.json. Si el vídeo aún no tiene timing.json,
//     escribe uno con los títulos de los fotogramas, que final-voice.mjs necesita.
//
// Después: node portfolio/video/final-voice.mjs <vídeo> --cuts voice-cuts-heygen.json. El audio va fuera de git.

import { spawnSync } from 'node:child_process';
import { copyFileSync, existsSync, mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const videosDir = dirname(fileURLToPath(import.meta.url));

/** Cómo se escriben, para la voz, los nombres que pronuncia mal (comunes a la serie; video.json → spoken los amplía). */
const SPOKEN = {
  'monA Bank': 'Monei Bank',
  Auth0: 'Auth Zero',
  htmx: 'hache te eme equis',
  JPA: 'jota pe a',
  H2: 'hache dos',
};

function fail(message) {
  console.error(`heygen-voice: ${message}`);
  process.exit(2);
}

/** La narración de cada fotograma del storyboard, con su título. */
export function storyboardFrames(storyboard) {
  const frames = [];
  let current = null;
  for (const line of storyboard.split(/\r?\n/)) {
    const heading = line.match(/^##\s+Frame\s+(\d+)\s+[—-]\s+(.+)$/);
    if (heading) {
      current = { frame: Number(heading[1]), title: heading[2].trim(), voiceover: null };
      frames.push(current);
    }
    const voiceover = line.match(/^- voiceover:\s*(.+)$/);
    if (voiceover && current) current.voiceover = voiceover[1].trim();
  }
  return frames.filter((f) => f.voiceover);
}

/** El texto de un fotograma tal como lo tiene que decir la voz. */
export function spokenText(text, spoken) {
  let result = text;
  // Primero las expresiones más largas, para que «monA Bank» no lo pise una regla de una sola palabra
  for (const [written, said] of Object.entries(spoken).sort((a, b) => b[0].length - a[0].length)) {
    const escaped = written.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
    result = result.replace(new RegExp(`(?<![\\p{L}\\d])${escaped}(?![\\p{L}\\d])`, 'gu'), said);
  }
  return result;
}

const wordCount = (text) => text.split(/\s+/).filter(Boolean).length;

/**
 * Dónde cortar cada fotograma: desde la mitad de la pausa anterior hasta la mitad de la siguiente (el primero desde 0,
 * el último hasta el final del audio).
 */
export function cutsFor(blockWords, words, duration) {
  const total = blockWords.reduce((a, b) => a + b, 0);
  if (total !== words.length) {
    fail(`el audio tiene ${words.length} palabras y el texto ${total}: no se puede cortar por fotogramas`);
  }
  const spans = [];
  let i = 0;
  for (const count of blockWords) {
    spans.push({ start: words[i].start_time, end: words[i + count - 1].end_time });
    i += count;
  }
  return spans.map((span, k) => ({
    from: k === 0 ? 0 : (spans[k - 1].end + span.start) / 2,
    to: k + 1 < spans.length ? (span.end + spans[k + 1].start) / 2 : duration,
  }));
}

function main() {
  const [slug, mode, file] = process.argv.slice(2);
  if (!slug || !['--text', '--split'].includes(mode)) {
    fail('uso: node portfolio/video/heygen-voice.mjs <vídeo> --text | --split <respuesta.json>');
  }
  const videoDir = join(videosDir, slug);
  const settingsFile = join(videoDir, 'video.json');
  const settings = existsSync(settingsFile) ? JSON.parse(readFileSync(settingsFile, 'utf8')) : {};
  const spoken = { ...SPOKEN, ...(settings.spoken ?? {}) };
  const frames = storyboardFrames(readFileSync(join(videoDir, 'STORYBOARD.md'), 'utf8'));
  if (frames.length === 0) fail('el storyboard no tiene ninguna línea «- voiceover:»');
  const texts = frames.map((f) => spokenText(f.voiceover, spoken));

  if (mode === '--text') {
    process.stdout.write(`${texts.join('\n\n')}\n`);
    return;
  }

  if (!file) fail('falta la respuesta de create_speech (--split <respuesta.json>)');
  const response = JSON.parse(readFileSync(file, 'utf8'));
  const words = (response.original_words ?? []).filter((w) => w.text.trim());
  const outDir = join(videoDir, 'audio', 'heygen');
  mkdirSync(outDir, { recursive: true });
  const full = join(outDir, 'full.wav');
  const download = spawnSync('curl', ['-sS', '-f', '-o', full, response.audio_url], { encoding: 'utf8' });
  if (download.status !== 0) fail(`no se pudo descargar el audio: ${download.stderr}`);
  copyFileSync(file, join(outDir, 'speech.json'));

  const cuts = cutsFor(texts.map(wordCount), words, response.duration);
  frames.forEach((frame, k) => {
    const out = join(outDir, `${String(frame.frame).padStart(2, '0')}.wav`);
    const cut = spawnSync('ffmpeg', ['-v', 'error', '-y', '-ss', String(cuts[k].from), '-to', String(cuts[k].to), '-i', full,
      '-c:a', 'pcm_s16le', out], { encoding: 'utf8' });
    if (cut.status !== 0) fail(`no se pudo cortar el fotograma ${frame.frame}: ${cut.stderr}`);
    console.log(`heygen-voice: fotograma ${frame.frame} · ${cuts[k].from.toFixed(2)}–${cuts[k].to.toFixed(2)} s`);
  });

  const voiceCuts = {
    note: 'Narración generada con la voz del avatar de HeyGen del usuario (create_speech, una sola llamada) y cortada por '
      + 'fotogramas con heygen-voice.mjs a mitad de la pausa entre ellos; el audio está en audio/heygen/, fuera de git.',
    frames: frames.map((f) => ({ frame: f.frame, take: `heygen/${String(f.frame).padStart(2, '0')}.wav` })),
  };
  writeFileSync(join(videoDir, 'voice-cuts-heygen.json'), `${JSON.stringify(voiceCuts, null, 2)}\n`);
  const timingFile = join(videoDir, 'timing.json');
  if (!existsSync(timingFile)) {
    const skeleton = { frames: frames.map((f) => ({ frame: f.frame, title: f.title, start: 0, end: 0 })) };
    writeFileSync(timingFile, `${JSON.stringify(skeleton, null, 2)}\n`);
  }
  console.log(`heygen-voice: ${frames.length} fotogramas en ${outDir} · voice-cuts-heygen.json`);
}

if (process.argv[1] && fileURLToPath(import.meta.url) === process.argv[1]) main();
