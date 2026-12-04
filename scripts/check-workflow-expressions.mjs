#!/usr/bin/env node
// Sin expresiones en los scripts del CI (#244, OWASP A08 · inyección de script). GitHub sustituye cada `${{ … }}` de un
// «run:» antes de que la shell lea el script: un nombre de rama, un título de issue o el cuerpo de una PR con `";…;"`
// se ejecutaría como código, con los secretos del paso. Los valores van por `env:` (o por las variables que GitHub pone
// en todos los pasos, como `$GITHUB_REF_NAME`) y se usan entre comillas: la shell los trata como texto.
//
// La regla es simple a propósito: ninguna expresión dentro de un «run:», aunque sea inofensiva (`${{ secrets.X }}`).
// Una lista de contextos «peligrosos» sería fácil de equivocar. Fuera de «run:» (`env:`, `with:`, `if:`) se aceptan:
// GitHub las evalúa sin pasar por la shell.
//
//   node scripts/check-workflow-expressions.mjs                # .github/workflows
//   node scripts/check-workflow-expressions.mjs <directorio>
//
// Lee el YAML línea a línea con expresiones regulares: sin dependencias.

import { readdirSync, readFileSync, realpathSync } from 'node:fs';
import { dirname, join, relative } from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';

/**
 * La clave «run» de una línea, en cualquier forma de YAML: `run:`, `- run:`, `"run":` o dentro de una forma en línea
 * (`- { name: x, run: … }`). No vale una clave que solo termina en «run» (`dry-run:`, `rerun:`). Captura el valor.
 */
const RUN_KEY = /(?:^|[\s{,])(['"]?)run\1\s*:(.*)$/;
const EXPRESSION = '${{';

const indentOf = (line) => line.length - line.trimStart().length;

/** La columna de la clave «run» (tras el guion de `- run:`): las claves hermanas, como `env:`, van en ella. */
function keyColumn(line, match) {
  const start = match.index;
  return /[\s{,]/.test(line[start] ?? '') ? start + 1 : start;
}

/**
 * Las líneas de los «run:» de un workflow que llevan una expresión, con su fichero y su línea (desde 1). El script de un
 * «run:» es su valor en la línea de la clave y las líneas siguientes más sangradas que la clave (un bloque `|` o `>`, o un
 * valor que sigue en la línea de abajo); acaba en la primera línea no vacía con la misma sangría o menos. Es una lectura
 * línea a línea, no un parser de YAML: un falso positivo es posible, nunca un falso verde.
 */
export function findExpressionsInRun(text, file) {
  const lines = text.replace(/\r\n?/g, '\n').split('\n');
  const found = [];
  let blockIndent = -1;
  lines.forEach((line, index) => {
    if (blockIndent >= 0) {
      if (line.trim() === '' || indentOf(line) > blockIndent) {
        if (line.includes(EXPRESSION)) found.push({ file, line: index + 1, text: line.trim() });
        return;
      }
      blockIndent = -1;
    }
    const key = line.trimStart().startsWith('#') ? null : RUN_KEY.exec(line);
    if (!key) return;
    blockIndent = keyColumn(line, key);
    const value = key[2].trim();
    if (value.includes(EXPRESSION)) found.push({ file, line: index + 1, text: value });
  });
  return found;
}

function main() {
  const root = join(dirname(fileURLToPath(import.meta.url)), '..');
  const directory = process.argv[2] ?? join(root, '.github', 'workflows');
  const workflows = readdirSync(directory).filter((name) => /\.ya?ml$/.test(name)).sort();
  const found = workflows.flatMap((name) => {
    const path = join(directory, name);
    return findExpressionsInRun(readFileSync(path, 'utf8'), relative(process.cwd(), path));
  });

  if (found.length > 0) {
    for (const { file, line, text } of found) console.error(`${file}:${line} ${text}`);
    console.error(`❌ ${found.length} expresión(es) \${{ }} dentro de un «run:». Pasa el valor por env: `
      + '(`env: { REF: ${{ github.ref_name }} }`) y úsalo entre comillas ("$REF") (ver scripts/README.md).');
    process.exit(1);
  }
  console.log(`✅ Ningún «run:» de ${workflows.length} workflow(s) lleva expresiones \${{ }}.`);
}

// Solo como programa, no al importarlo. Se compara con la ruta real: ejecutado por un enlace simbólico, argv[1] no es la
// ruta resuelta de import.meta.url y la guarda no se puede saltar en silencio.
const entry = process.argv[1];
if (entry && import.meta.url === pathToFileURL(realpathSync(entry)).href) main();
