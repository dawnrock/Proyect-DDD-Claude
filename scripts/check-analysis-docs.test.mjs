// Tests de check-analysis-docs.mjs (#296): qué clases citadas y qué reglas de negocio da por viejas la guarda, y que la
// línea de comandos falla con el documento y la línea de cada una. Se ejecutan con el runner de Node, sin dependencias:
//
//   node --test "scripts/*.test.mjs"

import { spawnSync } from 'node:child_process';
import { mkdirSync, mkdtempSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { dirname, join } from 'node:path';
import { after, describe, test } from 'node:test';
import assert from 'node:assert/strict';
import { fileURLToPath } from 'node:url';

import { declaredTypes, findMissingClasses, findRuleDrift } from './check-analysis-docs.mjs';

const script = join(dirname(fileURLToPath(import.meta.url)), 'check-analysis-docs.mjs');
const known = new Set(['CheckingAccount', 'AccountSummary', 'WebSecurityConfig']);
const missing = (text) => findMissingClasses(text, 'a.md', known);

describe('Una clase citada que no existe', () => {
  test('se señala con su documento y su línea', () => {
    assert.deepEqual(missing('Texto\n\nLo hace `CheckingAccountService`.\n'),
      [{ file: 'a.md', line: 3, name: 'CheckingAccountService' }]);
  });

  test('también con @, con un método, dentro de un genérico o en un diagrama', () => {
    assert.deepEqual(missing('`@ApplicationValue`').map((f) => f.name), ['ApplicationValue']);
    assert.deepEqual(missing('`OldService.open(...)`').map((f) => f.name), ['OldService']);
    assert.deepEqual(missing('`List<OldSummary>`').map((f) => f.name), ['OldSummary']);
    assert.deepEqual(missing('```\n│ OldCommands/Queries │\n```\n'), [{ file: 'a.md', line: 2, name: 'OldCommands' }]);
  });

  test('también si empieza por siglas o va con su paquete o su clase exterior', () => {
    assert.deepEqual(missing('`OAuth2OldHandler`').map((f) => f.name), ['OAuth2OldHandler']);
    assert.deepEqual(missing('`JWTOldSupport`').map((f) => f.name), ['JWTOldSupport']);
    assert.deepEqual(missing('`config.OldConfiguration`').map((f) => f.name), ['OldConfiguration']);
    assert.deepEqual(missing('`CheckingAccount.OldInner`').map((f) => f.name), ['OldInner']);
  });

  test('se señala una sola vez por línea', () => {
    assert.equal(missing('`OldService` y `OldService`').length, 1);
  });
});

describe('No se señala', () => {
  test('una clase del proyecto', () => {
    assert.deepEqual(missing('`CheckingAccount.open(...)`, `List<AccountSummary>` y `WebSecurityConfig`'), []);
  });

  test('una clase del JDK o de una librería que está en la lista', () => {
    assert.deepEqual(missing('`BigDecimal`, `@WebMvcTest` y `SecurityFilterChain`'), []);
  });

  test('una familia de nombres con comodín', () => {
    assert.deepEqual(missing('`*OldContract`, `OldQuery*` y `OldForm…`'), []);
  });

  test('una constante ni unas siglas', () => {
    assert.deepEqual(missing('`HIGH_NET_WORTH`, `REJECTED`, `EUR` y `POST /api/accounts`'), []);
  });

  test('una palabra en mayúscula fuera de código, ni un método o una ruta en minúscula', () => {
    assert.deepEqual(missing('GitHub Actions y OpenAPI, `reviewSegments()`, `docs/api/openapi.yaml`'), []);
  });
});

test('Una cadena con /* no es un comentario: no se pierde lo que se declara después', () => {
  const source = 'class First { String path = "/api/**"; record SecondRow() { } /** Fin. */ enum ThirdKind { A } }';
  assert.deepEqual([...declaredTypes(source)].sort(), ['First', 'SecondRow', 'ThirdKind']);
});

test('Los tipos declarados incluyen los anidados, y no lo que dice un comentario', () => {
  const source = 'package x;\n/** Una class Inventada. */\npublic final class Outer {\n'
    + '    record InnerRow(int a) { }\n    private enum InnerKind { A }\n    @interface InnerMark { }\n}\n'
    + 'interface OtherPort { }\n';
  assert.deepEqual([...declaredTypes(source)].sort(), ['InnerKind', 'InnerMark', 'InnerRow', 'OtherPort', 'Outer']);
});

describe('Las reglas de negocio', () => {
  const glossary = '| Rule | Description |\n| ---- | ---- |\n| R1 | One |\n| R2 | Two |\n';

  test('están al día si el resumen tiene las mismas que el glosario', () => {
    assert.deepEqual(findRuleDrift(glossary, '| R2 | Dos |\n| R1 | Una |\n'), { missing: [], unknown: [] });
  });

  test('se señala la que falta y la que el glosario no tiene; citarla en el texto no basta', () => {
    assert.deepEqual(findRuleDrift(glossary, 'La R2 dice…\n| R1 | Una |\n| R3 | Tres |\n'),
      { missing: ['R2'], unknown: ['R3'] });
  });
});

describe('La línea de comandos', () => {
  const root = mkdtempSync(join(tmpdir(), 'analysis-docs-test-'));
  after(() => rmSync(root, { recursive: true, force: true }));
  const write = (path, text) => {
    mkdirSync(dirname(join(root, path)), { recursive: true });
    writeFileSync(join(root, path), text);
  };
  const run = () => spawnSync(process.execPath, [script, root], { encoding: 'utf8' });

  write('src/main/java/x/CheckingAccount.java', 'class CheckingAccount { }');
  write('src/test/java/x/CheckingAccountTests.java', 'class CheckingAccountTests { }');
  write('docs/dominio/glosario.md', '| R1 | One |\n');

  test('pasa si los dos análisis están al día', () => {
    write('docs/analysis/technical-analysis.md', '`CheckingAccountTests`\n');
    write('docs/analysis/functional-analysis.md', '`CheckingAccount`\n\n| R1 | Una |\n');
    const result = run();
    assert.equal(result.status, 0, result.stderr);
  });

  test('falla y lista cada clase y cada regla', () => {
    write('docs/analysis/technical-analysis.md', '`OldService`\n');
    write('docs/analysis/functional-analysis.md', 'Sin reglas\n');
    const result = run();
    assert.equal(result.status, 1);
    assert.match(result.stderr, /technical-analysis\.md:1 OldService/);
    assert.match(result.stderr, /functional-analysis\.md.*R1/);
  });

  test('falla si el glosario no tiene ninguna regla: no puede dar un falso verde', () => {
    write('docs/dominio/glosario.md', 'Otro formato\n');
    write('docs/analysis/technical-analysis.md', '\n');
    write('docs/analysis/functional-analysis.md', '\n');
    assert.equal(run().status, 1);
  });
});
