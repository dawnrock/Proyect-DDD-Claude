# scripts/

Scripts deterministas que usan las skills, los hooks y el CI. Solo necesitan Node 18+ (sin dependencias npm), `gh` para las issues y, para `contract-test.mjs`, Java 21 y Schemathesis; `build-brand.mjs` necesita Node 22 y descarga sus paquetes de npm al ejecutarse.

## seed-issues.mjs

Crea las etiquetas, el milestone y las issues de una fase a partir de un JSON, con [GitHub CLI](https://cli.github.com/) autenticado (`gh auth login`).

```bash
node scripts/seed-issues.mjs -f scripts/issues-fase-1.json --dry-run   # revisar sin crear nada
node scripts/seed-issues.mjs -f scripts/issues-fase-1.json             # crear en el repo actual
node scripts/seed-issues.mjs -f scripts/issues-fase-2.json -R dawnrock/Proyect-DDD-Claude
```

| Opción | Descripción |
| ------ | ----------- |
| `-f`, `--file` | JSON de la fase (obligatorio) |
| `-R`, `--repo` | `owner/repo` (por defecto, el del directorio actual) |
| `-n`, `--dry-run` | Muestra lo que se crearía sin llamar a GitHub |

Es idempotente: no duplica etiquetas, milestones ni issues con el mismo título.

Los JSON son solo la **semilla** del backlog: una vez creadas, la fuente de verdad son las issues de GitHub. Por eso un hook (`.claude/hooks/block-backlog-json.mjs`) impide que Claude los lea.

## check-project-status.mjs

Lo ejecuta el CI en cada PR: si el cuerpo cierra una issue (`Closes #n`, `Fixes #n`…) y la PR no modifica `docs/ia/estado-del-proyecto.md`, falla. Sus anexos (`decisiones.md`, `pendientes.md`, `historial.md`) se actualizan según el paso 6.3 de `implement-plan`, pero el CI solo comprueba el estado.

```bash
git diff --name-only origin/Monolithic...HEAD | PR_BODY="Closes #5" node scripts/check-project-status.mjs -
```

## notify.mjs

Envía un mensaje push a Telegram. Lo usa el CI cuando falla; ni las skills ni los hooks avisan ya. Configuración en [docs/ia/notificaciones.md](../docs/ia/notificaciones.md).

```bash
node scripts/notify.mjs "Prueba desde Proyect-DDD-Claude"
```

## clean-merged-worktrees.mjs

Limpia lo que ya no sirve tras fusionar una PR en `origin/Monolithic` u `origin/Hexagonal`:

- los worktrees que dejan los teammates de `implement-plan-team` (`.claude/worktrees/agent-*`) cuya rama está fusionada y que no tienen cambios sin commitear;
- todas las ramas locales fusionadas que no estén en uso en ningún worktree, de teammates o no (`feat/*`, `docs/*`, `chore/*`...). Borrar una rama fusionada no pierde ningún commit.

```bash
node scripts/clean-merged-worktrees.mjs --dry-run   # lista lo que borraría
node scripts/clean-merged-worktrees.mjs             # borra
```

Se ejecuta solo tras cada `gh pr merge` con el hook `PostToolUse` de `.claude/settings.json` (`--hook`). Nunca toca el checkout principal, el worktree desde el que se ejecuta, los worktrees de sesiones (fuera de `agent-*`), los bloqueados ni los que tienen trabajo sin commitear. Nunca borra las ramas de fase, `master`, las ramas en uso ni las `claude/*`, que crea la app de Claude para sus sesiones. Solo reconoce fusiones con commit de merge, las que usa este repositorio. Si OneDrive bloquea una carpeta, la borra a mano y ejecuta `git worktree prune`.

## contract-test.mjs

Pruebas de contrato (#107, [ADR 0013](../docs/adr/0013-contract-tests-schemathesis.md)): arranca el jar de `target/` con el perfil `demo`, espera a `/actuator/health`, ejecuta [Schemathesis](https://schemathesis.readthedocs.io/) contra `docs/api/openapi.yaml` con la configuración de `schemathesis.toml` y detiene la aplicación. Sale con el código de Schemathesis; lo ejecuta el CI tras `./mvnw verify`.

Requisitos: Java 21, el jar construido (`./mvnw verify` o `./mvnw package`) y Schemathesis (`pip install schemathesis==4.33.4`, Python 3.10+).

```bash
node scripts/contract-test.mjs
CONTRACT_TEST_PORT=18080 SCHEMATHESIS=~/.venvs/st/bin/schemathesis node scripts/contract-test.mjs
```

| Variable | Por defecto | Descripción |
| -------- | ----------- | ----------- |
| `CONTRACT_TEST_PORT` | `8080` | Puerto en el que arranca la aplicación |
| `SCHEMATHESIS` | `schemathesis` | Ejecutable de Schemathesis (por ejemplo, el de un entorno virtual) |

## check-contract-version.mjs

Versionado del contrato (#112, [ADR 0014](../docs/adr/0014-contract-versioning.md)). Lo ejecuta el CI en cada PR: compara `docs/api/openapi.yaml` con el de la rama base. Si cambia, `info.version` debe subir; si [oasdiff](https://github.com/oasdiff/oasdiff) encuentra cambios incompatibles, debe subir la versión mayor. Sale con 1 si se incumple una regla y con 2 si falta algo para comprobarlo.

Requisitos: `git` con la rama base descargada y oasdiff (`go install github.com/oasdiff/oasdiff@v1.35.0`, Go 1.26 o posterior). Sale con 2 si la rama base no existe o si oasdiff no puede cargar un contrato (código 102), para que la comprobación nunca se salte en silencio.

```bash
BASE_REF=Hexagonal node scripts/check-contract-version.mjs
OASDIFF=~/go/bin/oasdiff node scripts/check-contract-version.mjs base.yaml nuevo.yaml   # dos ficheros, sin git
```

Lee los contratos con finales de línea LF o CRLF (#159): en Windows, con `core.autocrlf=true`, la copia de trabajo tiene CRLF y la rama base sale de git con LF; los dos se normalizan a LF antes de compararlos. Sus tests (`check-contract-version.test.mjs`, con el runner de Node y sin oasdiff) los ejecuta el CI en cada push y PR:

```bash
node --test "scripts/*.test.mjs"
```

## check-pinned-actions.mjs

Acciones del CI fijadas por SHA (#230, OWASP A08 · integridad del software). Lo ejecuta el CI en cada PR: falla si alguna `uses:` de `.github/workflows/` va por etiqueta o por rama (`@v7`, `@main`), que se pueden mover, o por una SHA corta. Lista el fichero y la línea de cada una.

Formas válidas:

- `owner/repo@<SHA de 40 caracteres> # vX.Y.Z`: la versión en el comentario es obligatoria, porque Dependabot la actualiza junto con la SHA y quien revisa la PR sabe qué versión es.
- Una acción local del repositorio: `./…`.
- Una imagen de Docker por su digest: `docker://imagen@sha256:<64 hex>`.

```bash
node scripts/check-pinned-actions.mjs                 # .github/workflows
node scripts/check-pinned-actions.mjs <directorio>
```

Para añadir o subir una acción a mano, se toma el commit de su versión exacta y se escribe con el comentario. Si la etiqueta es anotada, la línea `^{}` da el commit:

```bash
git ls-remote --tags https://github.com/actions/checkout 'v7.0.1*'
# uses: actions/checkout@3d3c42e5aac5ba805825da76410c181273ba90b1 # v7.0.1
```

Dependabot (`.github/dependabot.yml`, ecosistema `github-actions`) propone cada lunes las versiones nuevas con la SHA y el comentario ya actualizados. Sus tests (`check-pinned-actions.test.mjs`) se ejecutan con `node --test "scripts/*.test.mjs"`.

## check-analysis-docs.mjs

Análisis al día (#296). Falla, con el documento y la línea, si el análisis técnico o el funcional de `docs/analysis/` citan una clase que no está declarada en `src/`, o si el resumen de reglas del funcional no tiene las mismas que el glosario.

```bash
node scripts/check-analysis-docs.mjs                  # la raíz del repositorio
node scripts/check-analysis-docs.mjs <directorio>
```

- **Una clase del JDK o de una librería** se añade por su nombre a la lista `EXTERNAL` del script.
- **Lo que no ve:** nombres de una sola palabra (`Customer`), una clase que solo queda en `src/test`, una frase que deja de ser cierta sin nombrar una clase o una tecnología nueva que nadie menciona.

Sus tests (`check-analysis-docs.test.mjs`) se ejecutan con `node --test "scripts/*.test.mjs"`.

## check-workflow-expressions.mjs

Sin expresiones en los scripts del CI (#244, OWASP A08 · inyección de script). Lo ejecuta el CI en cada PR: falla si algún `run:` de `.github/workflows/` (en una línea o en un bloque `|` o `>`) lleva una expresión `${{ … }}`, y lista el fichero y la línea de cada una.

GitHub sustituye las expresiones antes de que la shell lea el script: un nombre de rama, un título de issue o el cuerpo de una PR con `";…;"` se ejecutaría como código, con los secretos del paso. Por eso los valores llegan al script como variables de entorno y se usan entre comillas:

```yaml
- env:
    HEAD_REF: ${{ github.head_ref }}
  run: echo "Rama de la PR: $HEAD_REF"
# o las variables que GitHub pone en todos los pasos: "$GITHUB_REF_NAME", "$GITHUB_REPOSITORY", "$GITHUB_RUN_ID"…
```

La regla es simple a propósito: ninguna expresión dentro de un `run:`, aunque sea inofensiva (`${{ secrets.X }}`). En `env:`, `with:` e `if:` sí se aceptan, porque GitHub las evalúa sin pasar por la shell. El `run:` de `defaults:` también se comprueba: un `working-directory: ${{ … }}` ahí es un falso positivo, aceptado (nunca un falso verde).

Límites (hoy no hay ninguno de los dos casos):

- Un `with:` que **es código** no se comprueba, como el `script:` de `actions/github-script`: `${{ github.event.issue.title }}` ahí sería inyección de JavaScript. Si se añade, el valor va por `env:` y se lee con `process.env`.
- Solo mira `.github/workflows/`. Las acciones compuestas (`.github/actions/*/action.yml`) no se comprueban.

```bash
node scripts/check-workflow-expressions.mjs           # .github/workflows
node scripts/check-workflow-expressions.mjs <directorio>
```

Sus tests (`check-workflow-expressions.test.mjs`) se ejecutan con `node --test "scripts/*.test.mjs"`.

## publish-claude-review.mjs

Publica en la PR la revisión automática de Claude y falla si no la hay (#287). Lo ejecuta el job `claude-review-result` de `.github/workflows/claude-code-review.yml` en cada commit: Claude devuelve la revisión como datos y este script la comprueba y deja un comentario que nombra el commit revisado, también cuando no hay hallazgos.

El check sale en rojo si Claude no devuelve ninguna revisión, si está incompleta (le falta un campo o Claude dice que no ha podido leer todos los cambios), si la PR ya tiene otro commit, si no declara haber mirado ningún fichero de la PR o si GitHub no acepta el comentario. **Un hallazgo bloqueante no lo pone en rojo:** frena la fusión por la regla 7 bis de `implement-plan`, que obliga a leer el comentario.

Demuestra que hay una revisión de ese commit, no que sea buena; el comentario lista los ficheros cambiados que Claude no declara como revisados.

```bash
REVIEW='{"completed":true,"summary":"…","reviewedFiles":["pom.xml"],"findings":[]}' PR_NUMBER=7 HEAD_SHA=<sha> \
  GITHUB_REPOSITORY=owner/repo GH_TOKEN=… node scripts/publish-claude-review.mjs   # publica un comentario de verdad
```

Sus tests (`publish-claude-review.test.mjs`) se ejecutan con `node --test "scripts/*.test.mjs"` y usan un servidor local en lugar de GitHub.

## security-watch.mjs

Recoge los datos de la skill `security-watch`: vulnerabilidades conocidas ([OSV](https://osv.dev), que incluye los avisos de GitHub) y cambios recientes de los documentos de OWASP que aplican al proyecto. No decide si algo nos afecta: eso lo hace la skill.

```bash
node scripts/security-watch.mjs                          # últimos 35 días, en Markdown
node scripts/security-watch.mjs --days 90 --json
NODE_USE_ENV_PROXY=1 node scripts/security-watch.mjs     # detrás de un proxy (sesiones en la nube)
```

- **Dependencias:** las del `pom.xml` con las transitivas (`dependency:list`), las acciones y herramientas con versión fija de `.github/workflows/`, Swagger UI y Motion. OSV no filtra por versión las acciones de GitHub, así que el script compara los rangos.
- **OWASP:** Top 10, API Security, ASVS y las Cheat Sheets de la lista `CHEAT_SHEETS`; al añadir una tecnología nueva, se añade su guía.
- **Salida:** código 1 si falló alguna fuente, y el informe dice cuál.

Necesita Node 22, Java 21, git y acceso a `api.osv.dev`, `github.com` y Maven Central. No forma parte del CI; sus tests (`security-watch.test.mjs`), sí.

## build-brand.mjs

Genera los SVG del logo de monA Bank (#178, [ADR 0022](../docs/adr/0022-brand-identity.md)) en `src/main/resources/static/brand/`: `monabank-stacked.svg` (bienvenidas), `monabank-horizontal.svg` (cabecera) y `favicon.svg`. Las letras van como trazos, y la gráfica se calcula con `static/js/brand-geometry.js`, el mismo módulo que usa la intro del login; sus tests (`brand-geometry.test.mjs`) también los ejecuta el CI.

No forma parte del build: se ejecuta a mano cuando cambia el logo o la tipografía, y los SVG se suben al repositorio. Es el único script que descarga paquetes de npm: necesita Node 22 e internet, y baja con `npm pack` (que comprueba la integridad contra el registro) `opentype.js` 2.0.0 y las instancias estáticas 400 y 700 de `@fontsource/tektur` 5.3.0 a una carpeta temporal que borra al acabar. Es determinista: con las mismas versiones, genera los mismos archivos.

```bash
node scripts/build-brand.mjs
```
