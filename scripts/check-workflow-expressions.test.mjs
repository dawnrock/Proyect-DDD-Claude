// Tests de check-workflow-expressions.mjs (#244, OWASP A08): qué «run:» rechaza la guarda por llevar una expresión
// `${{ }}` y cuáles acepta, y que la línea de comandos falla con la ruta y la línea de cada una. Se ejecutan con el
// runner de Node, sin dependencias:
//
//   node --test "scripts/*.test.mjs"

import { spawnSync } from 'node:child_process';
import { mkdtempSync, mkdirSync, rmSync, symlinkSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { dirname, join } from 'node:path';
import { after, describe, test } from 'node:test';
import assert from 'node:assert/strict';
import { fileURLToPath, pathToFileURL } from 'node:url';

import { findExpressionsInRun } from './check-workflow-expressions.mjs';

const script = join(dirname(fileURLToPath(import.meta.url)), 'check-workflow-expressions.mjs');

const steps = (...lines) => ['jobs:', '  build:', '    steps:', ...lines].join('\n') + '\n';
const lines = (found) => found.map(({ line }) => line);

describe('Una expresión dentro de un «run:» se rechaza con su fichero y su línea', () => {
  test('en un «run:» de una línea', () => {
    const found = findExpressionsInRun(steps('      - run: echo ${{ github.ref_name }}'), 'ci.yml');

    assert.deepEqual(found, [{ file: 'ci.yml', line: 4, text: 'echo ${{ github.ref_name }}' }]);
  });

  test('en la segunda línea de un bloque literal o plegado (|, >, >-)', () => {
    for (const indicator of ['|', '>', '>-']) {
      const text = steps('      - name: Aviso', `        run: ${indicator}`, '          node scripts/notify.mjs',
        '          "rama ${{ github.head_ref }}"');

      assert.deepEqual(lines(findExpressionsInRun(text, 'ci.yml')), [7], indicator);
    }
  });

  test('con «run:» bajo «- name:», tras un guion o con la clave entre comillas', () => {
    const text = steps('      - "run": echo ${{ github.event.issue.title }}',
      "      - name: x\n        'run': echo ${{ github.event.pull_request.body }}");

    assert.deepEqual(lines(findExpressionsInRun(text, 'ci.yml')), [4, 6]);
  });

  test('con el valor en la línea siguiente o en una forma en línea ({ run: … })', () => {
    const text = steps('      - run:', '          echo ${{ github.ref_name }}',
      '      - { name: x, run: "echo ${{ github.head_ref }}" }');

    assert.deepEqual(lines(findExpressionsInRun(text, 'ci.yml')), [5, 6]);
  });

  test('tras una línea en blanco o un comentario dentro del bloque, que siguen siendo parte del script', () => {
    const text = steps('      - run: |', '          echo uno', '', '          # ${{ github.ref_name }}',
      '          echo ${{ github.head_ref }}');

    assert.deepEqual(lines(findExpressionsInRun(text, 'ci.yml')), [7, 8]);
  });

  test('en el «run:» de «defaults:», aunque no pase por la shell (un falso positivo, nunca un falso verde)', () => {
    const text = ['defaults:', '  run:', '    shell: bash', '    working-directory: ${{ inputs.dir }}', 'jobs:']
      .join('\n');

    assert.deepEqual(lines(findExpressionsInRun(text, 'ci.yml')), [4]);
  });

  test('en todas las líneas del bloque que la lleven', () => {
    const text = steps('      - run: |', '          echo ${{ github.ref_name }}', '          echo ok',
      '          echo ${{ secrets.TOKEN }}');

    assert.deepEqual(lines(findExpressionsInRun(text, 'ci.yml')), [5, 7]);
  });
});

describe('Fuera de un «run:» la expresión se acepta', () => {
  test('en «env:», «with:» e «if:», que GitHub evalúa sin pasar por la shell', () => {
    const text = steps('      - if: failure()', '        env:', '          BRANCH: ${{ github.ref_name }}',
      '        run: echo "$BRANCH"', '      - uses: some/action@abc', '        with:',
      "          prompt: '${{ github.repository }}'", "      - if: ${{ contains(github.event.comment.body, 'x') }}",
      '        run: echo ok');

    assert.deepEqual(findExpressionsInRun(text, 'ci.yml'), []);
  });

  test('en el «run:» de «defaults:» sin expresiones', () => {
    const text = ['defaults:', '  run:', '    shell: bash', 'jobs:', '  build:', '    env:',
      '      REF: ${{ github.ref_name }}'].join('\n');

    assert.deepEqual(findExpressionsInRun(text, 'ci.yml'), []);
  });

  test('después de que acabe el bloque del «run:»', () => {
    const text = steps('      - run: |', '          echo "$GITHUB_REF_NAME"', '', '        env:',
      '          REF: ${{ github.ref_name }}');

    assert.deepEqual(findExpressionsInRun(text, 'ci.yml'), []);
  });

  test('en una línea comentada', () => {
    const text = steps('      # - run: echo ${{ github.ref_name }}', '      - run: echo ok');

    assert.deepEqual(findExpressionsInRun(text, 'ci.yml'), []);
  });

  test('en una clave que solo termina en «run» (rerun:, dry-run:)', () => {
    const text = steps('      - uses: some/action@abc', '        with:', '          dry-run: ${{ inputs.dry }}',
      '          rerun: ${{ inputs.rerun }}');

    assert.deepEqual(findExpressionsInRun(text, 'ci.yml'), []);
  });
});

describe('La línea de comandos', () => {
  const dir = mkdtempSync(join(tmpdir(), 'workflow-expressions-test-'));
  after(() => rmSync(dir, { recursive: true, force: true }));
  const run = (workflows) => spawnSync(process.execPath, [script, workflows], { encoding: 'utf8' });

  test('falla y lista cada expresión en un «run:» de los .yml y .yaml', () => {
    const workflows = join(dir, 'unsafe');
    mkdirSync(workflows);
    writeFileSync(join(workflows, 'ci.yml'), steps('      - run: echo ${{ github.ref_name }}'));
    writeFileSync(join(workflows, 'other.yaml'), steps('      - run: |', '          echo ${{ github.head_ref }}'));
    writeFileSync(join(workflows, 'notes.txt'), steps('      - run: echo ${{ github.ref_name }}'));

    const result = run(workflows);

    assert.equal(result.status, 1);
    assert.match(result.stderr, /ci\.yml:4 /);
    assert.match(result.stderr, /other\.yaml:5 /);
    assert.match(result.stderr, /env:/);
    assert.doesNotMatch(result.stderr, /notes\.txt/);
  });

  test('comprueba aunque se ejecute por un enlace simbólico', () => {
    const workflows = join(dir, 'linked');
    mkdirSync(workflows);
    writeFileSync(join(workflows, 'ci.yml'), steps('      - run: echo ${{ github.ref_name }}'));
    const link = join(dir, 'check-workflow-expressions-link.mjs');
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

  test('pasa si ningún «run:» lleva expresiones', () => {
    const workflows = join(dir, 'safe');
    mkdirSync(workflows);
    writeFileSync(join(workflows, 'ci.yml'),
      steps('      - env:', '          REF: ${{ github.ref_name }}', '        run: echo "$REF"'));

    const result = run(workflows);

    assert.equal(result.status, 0, result.stderr);
    assert.match(result.stdout, /1 workflow/);
  });
});
