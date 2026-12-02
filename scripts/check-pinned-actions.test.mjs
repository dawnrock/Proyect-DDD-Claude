// Tests de check-pinned-actions.mjs (#230, OWASP A08): qué «uses:» acepta la guarda y cuáles rechaza, y que la línea de
// comandos falla con la ruta y la línea de cada acción sin fijar. Se ejecutan con el runner de Node, sin dependencias:
//
//   node --test "scripts/*.test.mjs"

import { spawnSync } from 'node:child_process';
import { mkdtempSync, mkdirSync, rmSync, symlinkSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { dirname, join } from 'node:path';
import { after, describe, test } from 'node:test';
import assert from 'node:assert/strict';
import { fileURLToPath, pathToFileURL } from 'node:url';

import { findUnpinned } from './check-pinned-actions.mjs';

const script = join(dirname(fileURLToPath(import.meta.url)), 'check-pinned-actions.mjs');
const SHA = '3d3c42e5aac5ba805825da76410c181273ba90b1';
const DIGEST = 'a'.repeat(64);

const step = (uses) => `jobs:\n  build:\n    steps:\n      - uses: ${uses}\n`;

describe('Una «uses:» fijada se acepta', () => {
  test('por la SHA completa del commit, con la versión en un comentario', () => {
    assert.deepEqual(findUnpinned(step(`actions/checkout@${SHA} # v7.0.1`), 'ci.yml'), []);
  });

  test('con comillas, con «uses:» bajo «name:» y en una acción de un subdirectorio', () => {
    const text = `    steps:\n      - name: Revisión\n        uses: 'anthropics/claude-code-action@${SHA}' # v1.2.3\n`
      + `      - uses: "github/codeql-action/init@${SHA}"  # v3.28.0\n`;
    assert.deepEqual(findUnpinned(text, 'ci.yml'), []);
  });

  test('una acción local del propio repositorio', () => {
    assert.deepEqual(findUnpinned(step('./.github/actions/setup'), 'ci.yml'), []);
  });

  test('una imagen de Docker por su digest', () => {
    assert.deepEqual(findUnpinned(step(`docker://alpine@sha256:${DIGEST} # 3.20`), 'ci.yml'), []);
  });

  test('con finales de línea CRLF', () => {
    assert.deepEqual(findUnpinned(step(`actions/checkout@${SHA} # v7.0.1`).replace(/\n/g, '\r\n'), 'ci.yml'), []);
  });

  test('en la forma en línea de YAML, con la versión tras la llave', () => {
    assert.deepEqual(findUnpinned(`      - { name: x, uses: actions/checkout@${SHA} } # v7.0.1\n`, 'ci.yml'), []);
  });

  test('una línea comentada no cuenta', () => {
    assert.deepEqual(findUnpinned('      # - uses: actions/checkout@v7\n', 'ci.yml'), []);
  });
});

describe('Una «uses:» sin fijar se rechaza con su fichero y su línea', () => {
  for (const [why, uses] of [
    ['por etiqueta', 'actions/checkout@v7'],
    ['por rama', 'actions/checkout@main'],
    ['por una SHA corta', 'actions/checkout@3d3c42e'],
    ['por la SHA completa sin la versión en un comentario', `actions/checkout@${SHA}`],
    ['sin versión', 'actions/checkout'],
    ['una imagen de Docker por etiqueta', 'docker://alpine:3.20'],
    ['una imagen de Docker sin etiqueta ni digest', 'docker://alpine'],
    ['una SHA en mayúsculas', `actions/checkout@${SHA.toUpperCase()} # v7.0.1`],
    ['un workflow reutilizable por etiqueta', 'org/repo/.github/workflows/build.yml@v1'],
    ['un comentario que no es una versión', `actions/checkout@${SHA} # main`],
  ]) {
    test(why, () => {
      assert.deepEqual(findUnpinned(step(uses), 'ci.yml'), [{ file: 'ci.yml', line: 4, uses: uses.split(' ')[0] }]);
    });
  }

  for (const [why, text] of [
    ['en la forma en línea de YAML', '      - { uses: actions/checkout@v7 }\n'],
    ['en la forma en línea de YAML, tras otra clave', '      - { name: x, uses: actions/checkout@v7 }\n'],
    ['con la clave entre comillas', '      - "uses": actions/checkout@v7\n'],
    ['con el valor en la línea siguiente', '      - uses:\n          actions/checkout@v7\n'],
  ]) {
    test(why, () => {
      assert.deepEqual(findUnpinned(text, 'ci.yml'), [{ file: 'ci.yml', line: 1, uses: 'actions/checkout@v7' }]);
    });
  }
});

describe('La línea de comandos', () => {
  const dir = mkdtempSync(join(tmpdir(), 'pinned-actions-test-'));
  after(() => rmSync(dir, { recursive: true, force: true }));
  const run = (workflows) => spawnSync(process.execPath, [script, workflows], { encoding: 'utf8' });

  test('falla y lista cada acción sin fijar de los .yml y .yaml', () => {
    const workflows = join(dir, 'unpinned');
    mkdirSync(workflows);
    writeFileSync(join(workflows, 'ci.yml'), step('actions/checkout@v7'));
    writeFileSync(join(workflows, 'other.yaml'), step(`actions/setup-node@${SHA} # v7.0.0`) + step('actions/cache@v4'));
    writeFileSync(join(workflows, 'notes.txt'), step('actions/checkout@v7'));

    const result = run(workflows);

    assert.equal(result.status, 1);
    assert.match(result.stderr, /ci\.yml:4 actions\/checkout@v7/);
    assert.match(result.stderr, /other\.yaml:8 actions\/cache@v4/);
    assert.doesNotMatch(result.stderr, /notes\.txt/);
  });

  test('comprueba aunque se ejecute por un enlace simbólico', () => {
    const workflows = join(dir, 'linked');
    mkdirSync(workflows);
    writeFileSync(join(workflows, 'ci.yml'), step('actions/checkout@v7'));
    const link = join(dir, 'check-pinned-actions-link.mjs');
    symlinkSync(script, link);

    const result = spawnSync(process.execPath, [link, workflows], { encoding: 'utf8' });

    assert.equal(result.status, 1, 'un enlace simbólico no puede dar un falso verde');
  });

  test('importar el módulo no ejecuta la comprobación', () => {
    const result = spawnSync(process.execPath,
      ['--input-type=module', '-e', `await import(${JSON.stringify(pathToFileURL(script).href)})`],
      { encoding: 'utf8' });

    assert.equal(result.status, 0, result.stderr);
    assert.equal(result.stdout, '');
  });

  test('pasa si todas las acciones están fijadas', () => {
    const workflows = join(dir, 'pinned');
    mkdirSync(workflows);
    writeFileSync(join(workflows, 'ci.yml'), step(`actions/checkout@${SHA} # v7.0.1`));

    const result = run(workflows);

    assert.equal(result.status, 0, result.stderr);
  });
});
