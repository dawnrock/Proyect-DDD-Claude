#!/usr/bin/env node
// Recoge las novedades de seguridad para la skill security-watch: vulnerabilidades conocidas (OSV, que incluye los
// avisos de GitHub) de todo lo que usa el proyecto y cambios recientes de los documentos de OWASP que le aplican.
// Solo recoge datos: no decide si algo afecta al proyecto ni crea issues; eso lo hace la skill.
//
//   node scripts/security-watch.mjs                 # informe en Markdown de los últimos 35 días
//   node scripts/security-watch.mjs --days 90 --json
//   node scripts/security-watch.mjs --skip-maven    # sin resolver el árbol de Maven (más rápido, incompleto)
//
// Detrás de un proxy (sesiones en la nube), NODE_USE_ENV_PROXY=1 hace que fetch use HTTPS_PROXY.
//
// Mira también lo que Dependabot no ve: Motion (copiado a mano), Swagger UI (jsDelivr) y las herramientas con versión
// fija en ci.yml. Necesita Node 22, Java 21, git y acceso a api.osv.dev, github.com y Maven Central.
//
// Sale con 0 si lo ha recogido todo (haya o no novedades) y con 1 si falló alguna fuente: el informe dice cuál, para no
// confundir «no hay nada» con «no se pudo mirar».

import { execFile } from 'node:child_process';
import { mkdtempSync, readdirSync, readFileSync, realpathSync, rmSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { dirname, join } from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';
import { promisify, parseArgs } from 'node:util';

const run = promisify(execFile);
const root = join(dirname(fileURLToPath(import.meta.url)), '..');
const OSV = 'https://api.osv.dev/v1';
const DEFAULT_DAYS = 35; // algo más de un mes: dos ejecuciones mensuales seguidas se solapan y no queda un hueco
const TIMEOUT_MS = 30_000;
const MAX_BUFFER = 32 * 1024 * 1024;

/** Las guías de OWASP (Cheat Sheets) que aplican a lo que usa el proyecto; si entra una tecnología nueva, se añade. */
const CHEAT_SHEETS = [
  // Identidad, sesión y permisos (Auth0, JWT, login local, límites de intentos)
  'Access_Control', 'Authentication', 'Authorization', 'Cookie_Theft_Mitigation', 'Credential_Stuffing_Prevention',
  'Email_Validation_and_Verification', 'Insecure_Direct_Object_Reference_Prevention', 'JSON_Web_Token', 'OAuth2',
  'Password_Storage', 'Session_Management',
  // Web y API (Thymeleaf, htmx, CSP, REST)
  'Bean_Validation', 'CORS_Security', 'Clickjacking_Defense', 'Content_Security_Policy',
  'Cross-Site_Request_Forgery_Prevention', 'Cross_Site_Scripting_Prevention', 'DOM_Clobbering_Prevention',
  'DOM_based_XSS_Prevention', 'HTML5_Security', 'HTTP_Headers', 'HTTP_Strict_Transport_Security', 'Input_Validation',
  'Mass_Assignment', 'REST_Security', 'Server_Side_Template_Injection_Prevention', 'Third_Party_Javascript_Management',
  'Unvalidated_Redirects_and_Forwards', 'Web_Cache_Security', 'Web_Frontend_Security', 'XS_Leaks',
  // Negocio, datos y Java
  'Business_Logic_Security', 'Cryptographic_Storage', 'Database_Security', 'Denial_of_Service', 'Error_Handling',
  'Injection_Prevention_in_Java', 'Java_Security', 'Logging', 'Logging_Vocabulary', 'Query_Parameterization',
  'SQL_Injection_Prevention', 'Server_Side_Request_Forgery_Prevention', 'Transaction_Authorization',
  'User_Privacy_Protection',
  // Entrega: CI, dependencias, Docker, secretos y el agente de claude-code-review.yml
  'CI_CD_Security', 'Docker_Security', 'GitHub_Actions_Security', 'LLM_Prompt_Injection_Prevention',
  'Secrets_Management', 'Software_Supply_Chain_Security', 'Vulnerable_Dependency_Management',
];

/** Los documentos de OWASP que se vigilan: repositorio y ficheros que interesan. */
export const OWASP_SOURCES = [
  { repo: 'Top10', include: /^20\d\d\/docs\/en\/.*\.md$/ },
  { repo: 'API-Security', include: /^editions\/20\d\d\/en\/.*\.md$/ },
  { repo: 'ASVS', include: /^\d[\w.]*\/en\/.*\.md$/ },
  { repo: 'CheatSheetSeries', include: new RegExp(`^cheatsheets/(${CHEAT_SHEETS.join('|')})_Cheat_Sheet\\.md$`) },
];

/** Las dependencias de `dependency:list`: `grupo:artefacto:tipo[:clasificador]:versión:ámbito`. */
export function parseMavenList(text) {
  const found = new Map();
  for (const line of text.split(/\r?\n/)) {
    const parts = line.trim().split(/\s/)[0].split(':');
    if (parts.length < 5 || !/^(compile|runtime|provided|test|system)$/.test(parts.at(-1))) continue;
    const name = `${parts[0]}:${parts[1]}`;
    const version = parts.at(-2);
    found.set(`${name}@${version}`, { ecosystem: 'Maven', name, version, where: `pom.xml (${parts.at(-1)})` });
  }
  return [...found.values()];
}

/** Las acciones de un workflow, con la versión de su comentario (`uses: actions/checkout@<sha> # v7.0.1`). */
export function parseActions(text, file) {
  return [...text.matchAll(/uses:\s*([\w.-]+\/[\w.-]+)[\w./-]*@[0-9a-f]{40}\s*#\s*v?(\d[\w.]*)/g)]
    .map(([, name, version]) => ({ ecosystem: 'GitHub Actions', name, version, where: file }));
}

/** Las herramientas con versión fija de un workflow (npx, pip y go install). */
export function parseTools(text, file) {
  const tools = [];
  for (const [, name, version] of text.matchAll(/npx\s+(?:-\S+\s+)*((?:@[\w.-]+\/)?[\w.-]+)@(\d[\w.-]*)/g)) {
    tools.push({ ecosystem: 'npm', name, version, where: file });
  }
  for (const [, name, version] of text.matchAll(/pip install\s+([\w.-]+)==(\d[\w.]*)/g)) {
    tools.push({ ecosystem: 'PyPI', name, version, where: file });
  }
  for (const [, name, version] of text.matchAll(/go install\s+([\w./-]+)@v(\d[\w.-]*)/g)) {
    tools.push({ ecosystem: 'Go', name, version, where: file });
  }
  return tools;
}

/** Los paquetes de npm citados como `paquete@versión` en un fichero propio (Swagger UI, Motion). */
export function parseNpmMention(text, name, file) {
  const match = new RegExp(`${name}@(\\d+\\.\\d+\\.\\d+)`).exec(text);
  if (!match) throw new Error(`No encuentro la versión de ${name} en ${file}`);
  return { ecosystem: 'npm', name, version: match[1], where: file };
}

/** Compara versiones numéricas por partes; una parte que falta vale 0 («46» = «46.0.0»). */
export function compareVersions(a, b) {
  const [left, right] = [a, b].map((v) => v.replace(/^v/, '').split(/[.-]/).map((p) => Number.parseInt(p, 10) || 0));
  for (let i = 0; i < Math.max(left.length, right.length); i++) {
    const difference = (left[i] ?? 0) - (right[i] ?? 0);
    if (difference !== 0) return Math.sign(difference);
  }
  return 0;
}

/**
 * Si un aviso de OSV afecta a la versión, según sus rangos. Hace falta con las acciones de GitHub: OSV no las filtra por
 * versión (responde vacío), así que se piden todos los avisos de la acción y se comparan aquí.
 */
export function affects(vulnerability, name, version) {
  return (vulnerability.affected ?? [])
    .filter((affected) => affected.package?.name?.toLowerCase() === name.toLowerCase())
    .some((affected) => affected.versions?.includes(version) || (affected.ranges ?? []).some((range) => {
      let inside = false;
      for (const event of range.events ?? []) {
        if (event.introduced !== undefined && compareVersions(version, event.introduced) >= 0) inside = true;
        if (event.fixed !== undefined && compareVersions(version, event.fixed) >= 0) inside = false;
        if (event.last_affected !== undefined && compareVersions(version, event.last_affected) > 0) inside = false;
      }
      return inside;
    }));
}

/** El resumen de un aviso: lo justo para valorarlo y encontrarlo. */
export function summarize(vulnerability, dependency) {
  const fixed = (vulnerability.affected ?? [])
    .filter((affected) => affected.package?.name?.toLowerCase() === dependency.name.toLowerCase())
    .flatMap((affected) => affected.ranges ?? []).flatMap((range) => range.events ?? [])
    .map((event) => event.fixed).filter(Boolean);
  return {
    id: vulnerability.id,
    aliases: vulnerability.aliases ?? [],
    severity: vulnerability.database_specific?.severity ?? 'UNKNOWN',
    summary: vulnerability.summary ?? (vulnerability.details ?? '').slice(0, 200),
    published: vulnerability.published,
    fixed: [...new Set(fixed)],
    url: `https://osv.dev/vulnerability/${vulnerability.id}`,
    dependency,
  };
}

/** Los commits de `git log --format=%x1e%h%x1f%as%x1f%s --name-only` que tocan algún documento que interesa. */
export function parseGitLog(text, repo, include) {
  return text.split('\x1e').slice(1).map((entry) => {
    const [header, ...files] = entry.split('\n');
    const [hash, date, subject] = header.split('\x1f');
    return { repo, hash, date, subject, files: files.map((f) => f.trim()).filter((f) => include.test(f)) };
  }).filter((commit) => commit.files.length > 0)
    .map((commit) => ({ ...commit, url: `https://github.com/OWASP/${repo}/commit/${commit.hash}` }));
}

async function osv(path, body) {
  const response = await fetch(`${OSV}${path}`, {
    method: body ? 'POST' : 'GET',
    body: body ? JSON.stringify(body) : undefined,
    signal: AbortSignal.timeout(TIMEOUT_MS),
  });
  if (!response.ok) throw new Error(`OSV respondió ${response.status} a ${path}`);
  return response.json();
}

async function mavenDependencies(work) {
  const output = join(work, 'dependencies.txt');
  const windows = process.platform === 'win32';
  await run(windows ? 'mvnw.cmd' : './mvnw', ['-q', '-B', 'dependency:list', `-DoutputFile=${output}`],
    { cwd: root, maxBuffer: MAX_BUFFER, shell: windows });
  const list = parseMavenList(readFileSync(output, 'utf8'));
  if (list.length === 0) throw new Error('dependency:list no devolvió ninguna dependencia');
  return list;
}

/** Lo que usa el proyecto y no está en el pom.xml: acciones, herramientas del CI, Swagger UI y Motion. */
function pinnedDependencies() {
  const workflows = join(root, '.github', 'workflows');
  const pinned = readdirSync(workflows).filter((file) => /\.ya?ml$/.test(file)).flatMap((file) => {
    const text = readFileSync(join(workflows, file), 'utf8');
    return [...parseActions(text, `.github/workflows/${file}`), ...parseTools(text, `.github/workflows/${file}`)];
  });
  const mentions = [['swagger-ui-dist', 'src/main/resources/static/api-docs/index.html'],
    ['motion', 'src/main/resources/static/vendor/motion/README.md']]
    .map(([name, file]) => parseNpmMention(readFileSync(join(root, file), 'utf8'), name, file));
  return [...new Map([...pinned, ...mentions].map((d) => [`${d.ecosystem}:${d.name}@${d.version}`, d])).values()];
}

async function vulnerabilities(dependencies) {
  const actions = dependencies.filter((d) => d.ecosystem === 'GitHub Actions');
  const versioned = dependencies.filter((d) => d.ecosystem !== 'GitHub Actions');
  const { results } = await osv('/querybatch', {
    queries: versioned.map(({ ecosystem, name, version }) => ({ package: { ecosystem, name }, version })),
  });
  const found = await Promise.all(results.flatMap((result, i) => (result.vulns ?? [])
    .map(async ({ id }) => summarize(await osv(`/vulns/${id}`), versioned[i]))));
  const ofActions = await Promise.all(actions.map(async (dependency) => {
    const { vulns = [] } = await osv('/query', { package: { ecosystem: dependency.ecosystem, name: dependency.name } });
    return vulns.filter((v) => affects(v, dependency.name, dependency.version)).map((v) => summarize(v, dependency));
  }));
  return [...found, ...ofActions.flat()];
}

async function owaspChanges({ repo, include }, days, work) {
  const directory = join(work, repo);
  // Sin los contenidos (blob:none): solo hacen falta los mensajes y los nombres de los ficheros
  await run('git', ['clone', '--quiet', '--bare', '--filter=blob:none', '--single-branch',
    `https://github.com/OWASP/${repo}.git`, directory], { maxBuffer: MAX_BUFFER });
  const { stdout } = await run('git', ['-C', directory, 'log', `--since=${days}.days`, '--no-merges', '--name-only',
    '--format=%x1e%h%x1f%as%x1f%s'], { maxBuffer: MAX_BUFFER });
  return parseGitLog(stdout, repo, include);
}

/** El informe en Markdown. */
export function toMarkdown({ days, checked, vulnerabilities: found, owasp, failures }) {
  const lines = [`# Novedades de seguridad (${days} días)`, '',
    `Dependencias comprobadas en OSV: ${checked}. Vulnerabilidades: ${found.length}. Cambios de OWASP: ${owasp.length}.`];
  if (failures.length > 0) lines.push('', '## Fuentes que fallaron', '', ...failures.map((f) => `- ${f}`));
  lines.push('', '## Vulnerabilidades', '', ...(found.length === 0 ? ['Ninguna.'] : found.map((v) =>
    `- **${v.id}** (${v.severity}) ${v.dependency.name} ${v.dependency.version} · ${v.dependency.where} · `
    + `corregida en ${v.fixed.join(', ') || '—'} · ${v.summary} · ${v.url}`)));
  lines.push('', '## Cambios de OWASP', '', ...(owasp.length === 0 ? ['Ninguno.'] : owasp.map((c) =>
    `- ${c.date} · ${c.repo} · ${c.subject} · ${c.files.join(', ')} · ${c.url}`)));
  return `${lines.join('\n')}\n`;
}

async function main() {
  const { values } = parseArgs({ options: {
    days: { type: 'string', default: String(DEFAULT_DAYS) },
    json: { type: 'boolean', default: false },
    'skip-maven': { type: 'boolean', default: false },
  } });
  const days = Number(values.days);
  if (!Number.isInteger(days) || days < 1) throw new Error('--days debe ser un número entero de días');

  const failures = [];
  const attempt = async (name, action) => {
    try {
      return await action();
    } catch (error) {
      failures.push(`${name}: ${[error.message.split('\n')[0], error.cause?.message].filter(Boolean).join(' · ')}`);
      return [];
    }
  };
  const work = mkdtempSync(join(tmpdir(), 'security-watch-'));
  try {
    const [dependencies, ...owasp] = await Promise.all([
      (async () => {
        if (values['skip-maven']) failures.push('Maven: omitido con --skip-maven');
        const maven = values['skip-maven'] ? [] : await attempt('Maven', () => mavenDependencies(work));
        const all = [...maven, ...await attempt('Versiones fijadas', async () => pinnedDependencies())];
        return { all, found: await attempt('OSV', () => vulnerabilities(all)) };
      })(),
      ...OWASP_SOURCES.map((source) => attempt(`OWASP/${source.repo}`, () => owaspChanges(source, days, work))),
    ]);
    const report = { days, checked: dependencies.all.length, vulnerabilities: dependencies.found, owasp: owasp.flat(),
      failures };
    process.stdout.write(values.json ? `${JSON.stringify(report, null, 2)}\n` : toMarkdown(report));
    process.exitCode = failures.length > 0 ? 1 : 0;
  } finally {
    rmSync(work, { recursive: true, force: true });
  }
}

if (process.argv[1] && import.meta.url === pathToFileURL(realpathSync(process.argv[1])).href) {
  main().catch((error) => {
    console.error(error.message);
    process.exitCode = 1;
  });
}
