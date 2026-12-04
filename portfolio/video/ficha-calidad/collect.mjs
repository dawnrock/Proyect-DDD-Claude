#!/usr/bin/env node
// Datos de la ficha de calidad (#194): lee las cifras del propio repositorio, las escribe en
// portfolio/video/ficha-calidad/data.json y las copia en el bloque /* data:begin */ … /* data:end */ de cada escena,
// que las enseña. No inventa nada: si falta una fuente, falla y dice cuál. Ejecutarlo dos veces sin cambios en el
// repositorio da el mismo data.json (las cifras de GitHub solo cambian si se cierran issues o se fusionan PRs).
//
// Requisitos: un `./mvnw verify` reciente (los informes de Surefire en target/) y `gh` con acceso al repositorio.
//
//   node portfolio/video/ficha-calidad/collect.mjs [--offline]
//     --offline: sin la API de GitHub (deja las cifras de issues y PRs que ya hubiera en data.json).

import { spawnSync } from 'node:child_process';
import { existsSync, readFileSync, readdirSync, writeFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const videoDir = dirname(fileURLToPath(import.meta.url));
const root = join(videoDir, '..', '..', '..');
const REPO = 'dawnrock/Proyect-DDD-Claude';

function fail(message) {
  console.error(`collect: ${message}`);
  process.exit(2);
}

const read = (path) => {
  const full = join(root, path);
  if (!existsSync(full)) fail(`no existe ${path}`);
  return readFileSync(full, 'utf8');
};

/** Tests del último ./mvnw verify: la suma de `tests` de los informes de Surefire. */
function tests() {
  const dir = join(root, 'target', 'surefire-reports');
  if (!existsSync(dir)) fail('no hay informes de Surefire: ejecuta antes ./mvnw verify');
  let total = 0;
  for (const file of readdirSync(dir).filter((f) => /^TEST-.*\.xml$/.test(f)).sort()) {
    const head = readFileSync(join(dir, file), 'utf8').slice(0, 2000);
    const match = head.match(/<testsuite\b[^>]*\btests="(\d+)"/);
    if (!match) fail(`${file} no tiene el número de tests`);
    total += Number(match[1]);
  }
  if (total === 0) fail('los informes de Surefire no tienen ningún test');
  return total;
}

/** Reglas de ArchUnit: los @ArchTest de las clases de arquitectura de la raíz de los tests. */
function archRules() {
  const files = ['HexagonalArchitectureTests', 'DomainIsolationTests', 'AdapterTestIsolationTests'];
  return files.reduce((sum, name) => {
    const source = read(`src/test/java/com/dawnrock/ddd/${name}.java`);
    return sum + (source.match(/@ArchTest\b/g) ?? []).length;
  }, 0);
}

/** El mapa del OWASP Top 10 del modelo de amenazas: categorías analizadas y las que no aplican. */
function owasp() {
  const model = read('docs/arquitectura/threat-model.md');
  const section = model.split(/^## OWASP Top 10 \(2021\) map$/m)[1];
  if (!section) fail('el modelo de amenazas no tiene la sección «OWASP Top 10 (2021) map»');
  const rows = section.split(/^## /m)[0].split('\n').filter((l) => /^\| A\d\d /.test(l));
  const categories = rows.map((row) => {
    const [, name, where] = row.split('|').map((c) => c.trim());
    return { id: name.slice(0, 3), name: name.slice(4), applies: !/^Not applicable/i.test(where) };
  });
  if (categories.length !== 10) fail(`el mapa del OWASP tiene ${categories.length} categorías, no 10`);
  return categories;
}

/** Entradas de la línea base de PMD (vacía desde #182: todo aviso rompe el build). */
function pmdBaseline() {
  return read('pmd-baseline.properties').split('\n').filter((l) => l.trim() && !l.trim().startsWith('#')).length;
}

function github(query) {
  const result = spawnSync('gh', ['api', '-X', 'GET', 'search/issues', '-f', `q=repo:${REPO} ${query}`, '-f', 'per_page=1',
    '--jq', '.total_count'], { encoding: 'utf8' });
  if (result.status !== 0) fail(`la API de GitHub no respondió (${query}): ${result.stderr.trim()}`);
  return Number(result.stdout.trim());
}

const offline = process.argv.includes('--offline');
const dataFile = join(videoDir, 'data.json');
const previous = existsSync(dataFile) ? JSON.parse(readFileSync(dataFile, 'utf8')) : {};
const pom = read('pom.xml');
const openapi = read('docs/api/openapi.yaml');
const languages = readdirSync(join(root, 'src/main/resources/i18n')).filter((f) => /^messages(_[a-z]{2})?\.properties$/.test(f))
  .map((f) => (f.match(/_([a-z]{2})\./) ?? [null, 'es'])[1]).sort();

const data = {
  tests: tests(),
  archRules: archRules(),
  pmdBaseline: pmdBaseline(),
  findSecurityBugs: /findsecbugs-plugin/.test(pom),
  owasp: owasp(),
  apiVersion: (openapi.match(/^\s+version:\s*([\d.]+)/m) ?? fail('openapi.yaml sin info.version'))[1],
  languages,
  adrs: readdirSync(join(root, 'docs/adr')).filter((f) => /^\d{4}-.*\.md$/.test(f)).length,
  closedIssues: offline ? previous.closedIssues : github('is:issue is:closed'),
  mergedPrs: offline ? previous.mergedPrs : github('is:pr is:merged'),
  java: (pom.match(/<java\.version>(\d+)<\/java\.version>/) ?? fail('pom.xml sin java.version'))[1],
  springBoot: (pom.match(/<parent>[\s\S]*?<version>([\d.]+)<\/version>/) ?? fail('pom.xml sin el parent'))[1],
};
if (data.closedIssues === undefined || data.mergedPrs === undefined) fail('--offline sin un data.json anterior');

writeFileSync(dataFile, `${JSON.stringify(data, null, 2)}\n`);
const block = `/* data:begin */ const DATA = ${JSON.stringify(data)}; /* data:end */`;
const scenes = join(videoDir, 'compositions');
let updated = 0;
for (const file of existsSync(scenes) ? readdirSync(scenes).filter((f) => f.endsWith('.html')) : []) {
  const path = join(scenes, file);
  const source = readFileSync(path, 'utf8');
  const next = source.replace(/\/\* data:begin \*\/.*?\/\* data:end \*\//s, block);
  if (next !== source) {
    writeFileSync(path, next);
    updated += 1;
  }
}
console.log(`collect: ${data.tests} tests · ${data.archRules} reglas de ArchUnit · ${data.adrs} ADR · `
  + `${data.closedIssues} issues cerradas · ${data.mergedPrs} PRs fusionadas · ${updated} escenas con datos`);
