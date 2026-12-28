// Tests de security-watch.mjs, sin red: node --test scripts/security-watch.test.mjs
import assert from 'node:assert/strict';
import { test } from 'node:test';

import { OWASP_SOURCES, affects, compareVersions, parseActions, parseGitLog, parseMavenList, parseNpmMention, parseTools,
  summarize, toMarkdown } from './security-watch.mjs';

const SHA = 'a'.repeat(40);

test('lee las dependencias de Maven con y sin clasificador, sin repetirlas', () => {
  const list = parseMavenList(`
The following files have been resolved:
   org.postgresql:postgresql:jar:42.7.9:runtime -- module org.postgresql.jdbc
   io.netty:netty-transport:jar:linux-x86_64:4.2.8:compile
   org.postgresql:postgresql:jar:42.7.9:runtime
`);
  assert.deepEqual(list.map((d) => `${d.name}@${d.version}`),
    ['org.postgresql:postgresql@42.7.9', 'io.netty:netty-transport@4.2.8']);
});

test('lee la versión de una acción de su comentario, también con subcarpeta', () => {
  const actions = parseActions(`- uses: actions/checkout@${SHA} # v7.0.1\n  uses: github/codeql-action/init@${SHA} # v4`, 'ci.yml');
  assert.deepEqual(actions.map((d) => `${d.name}@${d.version}`), ['actions/checkout@7.0.1', 'github/codeql-action@4']);
});

test('lee las herramientas de npx, pip y go', () => {
  const tools = parseTools(`npx --yes @redocly/cli@2.71.0 lint x
pip install schemathesis==4.33.4
go install github.com/oasdiff/oasdiff@v1.35.0`, 'ci.yml');
  assert.deepEqual(tools.map((d) => `${d.ecosystem} ${d.name}@${d.version}`),
    ['npm @redocly/cli@2.71.0', 'PyPI schemathesis@4.33.4', 'Go github.com/oasdiff/oasdiff@1.35.0']);
});

test('si no encuentra la versión de un paquete copiado, falla en vez de callar', () => {
  assert.equal(parseNpmMention('npm/swagger-ui-dist@5.34.1/x.js', 'swagger-ui-dist', 'index.html').version, '5.34.1');
  assert.throws(() => parseNpmMention('sin versión', 'motion', 'README.md'), /motion en README\.md/);
});

test('compara versiones por partes numéricas', () => {
  assert.equal(compareVersions('45.0.7', '46.0.1'), -1);
  assert.equal(compareVersions('v10', '9.9'), 1);
  assert.equal(compareVersions('46', '46.0.0'), 0);
});

test('decide por los rangos si una acción está afectada', () => {
  const advisory = (events) => ({ id: 'GHSA-x', affected: [{ package: { name: 'tj-actions/changed-files' },
    ranges: [{ type: 'ECOSYSTEM', events }] }] });
  const fixed = advisory([{ introduced: '0' }, { fixed: '46.0.1' }]);
  assert.equal(affects(fixed, 'tj-actions/changed-files', '45.0.7'), true);
  assert.equal(affects(fixed, 'tj-actions/changed-files', '46.0.1'), false);
  assert.equal(affects(fixed, 'otra/accion', '45.0.7'), false);
  assert.equal(affects(advisory([{ introduced: '2' }, { last_affected: '3.1' }]), 'tj-actions/changed-files', '3.2'), false);
});

test('el resumen de un aviso lleva las versiones corregidas de esa dependencia', () => {
  const summary = summarize({ id: 'GHSA-x', summary: 's', affected: [
    { package: { name: 'a' }, ranges: [{ events: [{ introduced: '0' }, { fixed: '1.2' }] }] },
    { package: { name: 'b' }, ranges: [{ events: [{ fixed: '9' }] }] }] }, { name: 'a', version: '1.1' });
  assert.deepEqual(summary.fixed, ['1.2']);
  assert.equal(summary.severity, 'UNKNOWN');
});

test('del historial de OWASP solo quedan los commits de los documentos vigilados', () => {
  const { repo, include } = OWASP_SOURCES.find((source) => source.repo === 'CheatSheetSeries');
  const log = '\x1eabc\x1f2026-12-28\x1fdocs: JWT\n\ncheatsheets/JSON_Web_Token_Cheat_Sheet.md\ncheatsheets/Laravel_Cheat_Sheet.md\n'
    + '\x1edef\x1f2026-12-27\x1fdocs: Laravel\n\ncheatsheets/Laravel_Cheat_Sheet.md\n';
  const commits = parseGitLog(log, repo, include);
  assert.equal(commits.length, 1);
  assert.deepEqual(commits[0].files, ['cheatsheets/JSON_Web_Token_Cheat_Sheet.md']);
  assert.match(commits[0].url, /OWASP\/CheatSheetSeries\/commit\/abc$/);
});

test('el informe dice qué fuentes fallaron', () => {
  const report = toMarkdown({ days: 35, checked: 0, vulnerabilities: [], owasp: [], failures: ['OSV: fetch failed'] });
  assert.match(report, /## Fuentes que fallaron\n\n- OSV: fetch failed/);
});
