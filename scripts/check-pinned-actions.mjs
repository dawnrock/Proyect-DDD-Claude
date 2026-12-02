#!/usr/bin/env node
// Acciones del CI fijadas por SHA (#230, OWASP A08 · integridad del software). Una etiqueta (@v7) se puede mover: si el
// repositorio de una acción se compromete, la siguiente ejecución correría su código con los secretos del repositorio.
// Falla si alguna «uses:» de los workflows no va por la SHA completa del commit con su versión en un comentario
// (`uses: actions/checkout@<40 hex> # v7.0.1`, el formato que actualiza Dependabot). Valen también las acciones locales
// (./…) y las imágenes de Docker por digest (docker://…@sha256:…).
//
//   node scripts/check-pinned-actions.mjs                      # .github/workflows
//   node scripts/check-pinned-actions.mjs <directorio>
//
// Lee el YAML línea a línea con una expresión regular: sin dependencias.

import { readdirSync, readFileSync, realpathSync } from 'node:fs';
import { dirname, join, relative } from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';

/**
 * La clave «uses» de una línea, en cualquier forma de YAML: `uses:`, `- uses:`, `"uses":` o dentro de una forma en línea
 * (`- { name: x, uses: … }`). Captura lo que sigue a los dos puntos.
 */
const USES_KEY = /(?:^|[\s{,])(['"]?)uses\1\s*:(.*)$/;
/** El valor de una «uses:» (sin comillas) y lo que lo sigue en la línea. */
const VALUE = /^\s*(['"]?)([^'"\s#,}]+)\1(.*)$/;
const PINNED_ACTION = /^[\w.-]+\/[\w.\/-]+@[0-9a-f]{40}$/;
/** La versión en un comentario, también detrás del cierre de una forma en línea: `} # v7.0.1`. */
const VERSION_COMMENT = /^[\s,}]*#\s*v?\d/;
const DOCKER_DIGEST = /^docker:\/\/[^@\s]+@sha256:[0-9a-f]{64}$/;

/** Si el valor de una «uses:» está fijado, mirando también el comentario que la sigue. */
function isPinned(uses, rest) {
  if (uses.startsWith('./')) return true;
  if (uses.startsWith('docker://')) return DOCKER_DIGEST.test(uses);
  return PINNED_ACTION.test(uses) && VERSION_COMMENT.test(rest);
}

/**
 * Las «uses:» sin fijar de un workflow, con su fichero y su línea (desde 1). Si el valor va en la línea siguiente, se lee
 * de ella. Es una lectura línea a línea, no un parser de YAML: un bloque `run: |` con una línea que parezca una «uses:»
 * también se comprueba (un falso positivo, nunca un falso verde).
 */
export function findUnpinned(text, file) {
  const lines = text.replace(/\r\n?/g, '\n').split('\n');
  const unpinned = [];
  lines.forEach((line, index) => {
    const key = line.trimStart().startsWith('#') ? null : USES_KEY.exec(line);
    if (!key) return;
    let value = key[2];
    if (value.trim() === '' || value.trim().startsWith('#')) {
      value = lines.slice(index + 1).find((next) => next.trim() !== '') ?? '';
    }
    const match = VALUE.exec(value);
    if (!match || !isPinned(match[2], match[3])) {
      unpinned.push({ file, line: index + 1, uses: match ? match[2] : value.trim() });
    }
  });
  return unpinned;
}

function main() {
  const root = join(dirname(fileURLToPath(import.meta.url)), '..');
  const directory = process.argv[2] ?? join(root, '.github', 'workflows');
  const workflows = readdirSync(directory).filter((name) => /\.ya?ml$/.test(name)).sort();
  const unpinned = workflows.flatMap((name) => {
    const path = join(directory, name);
    return findUnpinned(readFileSync(path, 'utf8'), relative(process.cwd(), path));
  });

  if (unpinned.length > 0) {
    for (const { file, line, uses } of unpinned) console.error(`${file}:${line} ${uses}`);
    console.error(`❌ ${unpinned.length} acción(es) sin fijar por SHA. Fíjalas así: `
      + '`uses: owner/repo@<SHA de 40 caracteres> # vX.Y.Z` (ver scripts/README.md).');
    process.exit(1);
  }
  console.log(`✅ Las acciones de ${workflows.length} workflow(s) están fijadas por SHA.`);
}

// Solo como programa, no al importarlo. Se compara con la ruta real: ejecutado por un enlace simbólico, argv[1] no es la
// ruta resuelta de import.meta.url y la guarda no se puede saltar en silencio.
const entry = process.argv[1];
if (entry && import.meta.url === pathToFileURL(realpathSync(entry)).href) main();
