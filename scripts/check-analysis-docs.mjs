#!/usr/bin/env node
// Análisis al día (#296). Los dos análisis de docs/analysis/ se quedaron viejos sin que nada avisara: citaban clases que
// ya no existían y al funcional le faltaban reglas de negocio. Falla si:
//   - uno de los dos cita, en código o en un diagrama, una clase que no está declarada en src/ ni en la lista EXTERNAL;
//   - el resumen de reglas del análisis funcional no tiene las mismas que el glosario.
//
//   node scripts/check-analysis-docs.mjs                # la raíz del repositorio
//   node scripts/check-analysis-docs.mjs <directorio>
//
// Solo mira nombres de clase con dos mayúsculas o más (`CheckingAccount`, no `Customer`), y una clase que solo quede en
// src/test cuenta como existente. No ve una frase que deja de ser cierta sin nombrar una clase, ni una tecnología nueva
// que nadie menciona: eso sigue siendo cosa de quien revisa.

import { readdirSync, readFileSync, realpathSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';

const TECHNICAL = 'docs/analysis/technical-analysis.md';
const FUNCTIONAL = 'docs/analysis/functional-analysis.md';
const GLOSSARY = 'docs/dominio/glosario.md';

/** Clases del JDK y de las librerías que los análisis pueden citar. Se añaden por su nombre, sin patrones. */
const EXTERNAL = new Set([
  // JDK
  'BigDecimal', 'HttpClient', 'IllegalArgumentException', 'NullPointerException',
  // Spring
  'ControllerAdvice', 'EventListener', 'JdbcUserDetailsManager', 'MessageSource', 'MockMvc', 'MockitoBean',
  'PreAuthorize', 'ProblemDetail', 'RestController', 'RestControllerAdvice', 'SecurityFilterChain', 'SessionAttributes',
  'SpringBootTest', 'WebMvcTest', 'WithMockUser',
  // Lombok y JUnit
  'DisplayName', 'RequiredArgsConstructor',
]);

/** Un nombre con dos mayúsculas o más y alguna minúscula, también con siglas (`OAuth2…`) o tras un paquete. */
const CLASS_NAME = /(?<![\w*…/-])(?=\w*[a-z])[A-Z][a-z0-9]*[A-Z][A-Za-z0-9]*(?![\w*…])/g;
/** Cadenas, caracteres y comentarios en una sola pasada: así una cadena con «/*» no se toma por un comentario. */
const NOT_CODE = /"{3}[\s\S]*?"{3}|"(?:\\.|[^"\\\n])*"|'(?:\\.|[^'\\\n])+'|\/\*[\s\S]*?\*\/|\/\/.*$/gm;
const INLINE_CODE = /`([^`]+)`/g;
const RULE_ROW = /^\|\s*(R\d+)\s*\|/gm;

/** Los tipos que declara un fichero Java, también los anidados, sin contar los comentarios ni las cadenas. */
export function declaredTypes(source) {
  const code = source.replace(NOT_CODE, ' ');
  return new Set([...code.matchAll(/\b(?:class|record|interface|enum)\s+([A-Z]\w*)/g)].map((match) => match[1]));
}

/** Las clases citadas que no existen, con su documento y su línea (desde 1), una vez por línea. */
export function findMissingClasses(text, file, known) {
  const found = [];
  let inDiagram = false;
  text.replace(/\r\n?/g, '\n').split('\n').forEach((line, index) => {
    if (line.trimStart().startsWith('```')) {
      inDiagram = !inDiagram;
      return;
    }
    const code = inDiagram ? line : [...line.matchAll(INLINE_CODE)].map((match) => match[1]).join(' ');
    const names = new Set(code.match(CLASS_NAME) ?? []);
    for (const name of names) {
      if (!known.has(name) && !EXTERNAL.has(name)) found.push({ file, line: index + 1, name });
    }
  });
  return found;
}

const ruleRows = (text) => [...new Set([...text.matchAll(RULE_ROW)].map((match) => match[1]))];

/** Las reglas del glosario que el resumen no tiene, y las del resumen que el glosario no tiene. */
export function findRuleDrift(glossary, summary) {
  const expected = ruleRows(glossary);
  const actual = ruleRows(summary);
  return {
    missing: expected.filter((rule) => !actual.includes(rule)),
    unknown: actual.filter((rule) => !expected.includes(rule)),
  };
}

function projectTypes(root) {
  const types = new Set();
  for (const name of readdirSync(join(root, 'src'), { recursive: true })) {
    if (!name.endsWith('.java')) continue;
    for (const type of declaredTypes(readFileSync(join(root, 'src', name), 'utf8'))) types.add(type);
  }
  return types;
}

function main() {
  const root = process.argv[2] ?? join(dirname(fileURLToPath(import.meta.url)), '..');
  const read = (path) => readFileSync(join(root, path), 'utf8');
  const known = projectTypes(root);
  const glossary = read(GLOSSARY);
  const errors = [TECHNICAL, FUNCTIONAL]
    .flatMap((path) => findMissingClasses(read(path), path, known))
    .map(({ file, line, name }) => `${file}:${line} ${name} no existe en src/`);

  const { missing, unknown } = findRuleDrift(glossary, read(FUNCTIONAL));
  if (missing.length > 0) errors.push(`${FUNCTIONAL}: faltan reglas del glosario: ${missing.join(', ')}`);
  if (unknown.length > 0) errors.push(`${FUNCTIONAL}: reglas que el glosario no tiene: ${unknown.join(', ')}`);
  if (ruleRows(glossary).length === 0) errors.push(`${GLOSSARY}: no se ha encontrado ninguna regla (| R1 | …)`);

  if (errors.length > 0) {
    errors.forEach((error) => console.error(error));
    console.error('❌ Los análisis de docs/analysis/ no están al día. Corrígelos en esta PR; si la clase es del JDK o de '
      + 'una librería, añádela a EXTERNAL (ver scripts/README.md).');
    process.exit(1);
  }
  console.log('✅ Los análisis solo citan clases que existen y recogen todas las reglas del glosario.');
}

// Solo como programa, no al importarlo (ruta real, como en check-pinned-actions.mjs).
const entry = process.argv[1];
if (entry && import.meta.url === pathToFileURL(realpathSync(entry)).href) main();
