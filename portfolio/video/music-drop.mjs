// Segundo del vídeo en el que cae el golpe de la música de fondo (#189, #190), compartido por music-align.mjs (que
// coloca el tema) y render.mjs (que sube la música a primer plano en ese instante). video.json → music.dropOn:
//  - "last-frame-start": al empezar el último fotograma (cuando arranca la frase final);
//  - "last-line-end" (por defecto): justo cuando acaba la última palabra de la frase final, con un respiro de
//    `music.dropDelay` segundos (0,1 por defecto). Decisión del usuario del 01-12-2026: el golpe no debe pisar la frase.

/** @returns {number} segundos desde el principio del vídeo */
export function dropTime(timing, music = {}) {
  const last = timing.frames.at(-1);
  if (music.dropOn === 'last-frame-start') return last.start;
  const lineEnd = last.voiceEnd ?? last.end;
  return Number((lineEnd + (music.dropDelay ?? 0.1)).toFixed(3));
}
