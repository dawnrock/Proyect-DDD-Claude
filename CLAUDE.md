# CLAUDE.md

Proyecto de práctica: aplicar **DDD con Java 21 + Spring Boot 4.2** sobre el dominio de cuentas corrientes, y la **arquitectura de IA de Claude Code** (skills, agentes, hooks, issues de GitHub). Parte del estado del Lab 22 del curso de DDD (solo `domain.model`).

El proyecto mantiene dos "fotografías" en ramas separadas:

| Rama | Arquitectura | Milestone / etiqueta |
| ---- | ------------ | -------------------- |
| `master` | Punto de partida (Lab 22). **Congelada: no se toca nunca.** | — |
| `Monolithic` | Monolito en capas | `Fase 1 · Monolito en capas` / `fase:1-monolito` |
| `Hexagonal` | Puertos y adaptadores (se crea desde `Monolithic` al cerrar la fase 1) | `Fase 2 · Arquitectura hexagonal` / `fase:2-hexagonal` |

Antes de tocar código, comprueba en qué rama estás (`git branch --show-current`) y aplica **solo** las reglas de arquitectura de esa fase.

## Comandos

```bash
./mvnw verify                      # compila + todos los tests (JUnit + ArchUnit) + análisis estático (Checkstyle, PMD/CPD, SpotBugs; ADR 0020). Es la comprobación de "terminado"
./mvnw checkstyle:checkstyle pmd:pmd pmd:cpd spotbugs:spotbugs   # informes en target/ (tras compilar); -Dpmd.baseline= enseña también los smells de la línea base
./mvnw test -Dtest=CheckingAccountTests              # una clase de test
./mvnw test -Dtest='CheckingAccountTests#aRetail*'   # los métodos que empiezan así
./mvnw javadoc:javadoc             # web del Javadoc en español en target/reports/apidocs (ADR 0036)
./mvnw spring-boot:run             # arranca en :8080 con el perfil demo (tres cuentas y sus operaciones); GET /actuator/health → {"status":"UP"}
./mvnw spring-boot:run -Dspring-boot.run.profiles=default   # arranca sin datos de demostración
node scripts/contract-test.mjs                       # pruebas de contrato (Schemathesis) contra el jar; requiere ./mvnw verify y schemathesis instalado (ADR 0013)
```

- En Windows usa `mvnw.cmd`. Necesita Java 21 (`JAVA_HOME`).
- Búsquedas en el código: Grep/Glob y, para referencias, definiciones e implementaciones de símbolos Java, la herramienta `LSP` del plugin `jdtls-lsp` (activado en `.claude/settings.json`; necesita `jdtls` en el `PATH`). Sin `jdtls`, todo funciona con Grep (ADR 0027).
- Persistencia real con JPA y migraciones Flyway (ADR 0019): en local y en los tests, H2 en memoria en modo PostgreSQL (`jdbc:h2:mem:ddd`, consola en `/h2-console`); en producción (perfil `prod`, Render), PostgreSQL en Neon con `SPRING_DATASOURCE_URL`/`_USERNAME`/`_PASSWORD`. Los usuarios de Spring Security también están en la base de datos.
- Análisis estático (ADR 0020): las reglas están en `checkstyle.xml`, `pmd-ruleset.xml` y `spotbugs-exclude.xml`, y los smells que ya existían, en `pmd-baseline.properties`. Ante un falso positivo, exclusión acotada con un comentario que diga por qué; nunca se ignora un aviso ni se salta el análisis en el CI.

## Arquitectura por fase

**Fase 1 · `Monolithic` (capas):** `presentation` (`web` Thymeleaf, `rest`) → `application` → `domain` (`model`, `service`) y `persistence`; `persistence` solo conoce `domain`, y `domain` no conoce a nadie. Del dominio, `presentation` solo conoce `DomainException` y sus subclases, para traducirlas (D4). Las capas usan clases concretas, sin interfaces de puerto (ADR 0004). Lo verifica `LayeredArchitectureTests` (ArchUnit).

**Fase 2 · `Hexagonal`:** `domain.model` (modelo + puertos de salida), `domain.service`, `application` (servicios + puertos de entrada `*Commands`/`*Queries`, `listener`), `adapter.in.{cli,rest,web,scheduler}`, `adapter.out.{persistence,event,taxagency,exchangerate,telegram}`, `config`. Las dependencias apuntan siempre hacia el hexágono. Lo verifica `HexagonalArchitectureTests`.

En ambas fases el dominio no depende de Spring ni de `jakarta` y su estado es privado (`DomainIsolationTests`).

## Convenciones

- Código (clases, métodos, variables) y **documentación** (`docs/`: planes, contratos, ADR, arquitectura, glosario, OpenAPI; y las plantillas que los generan) en **inglés**. Toda la documentación está ya en inglés (#70). Excepciones, en español: `docs/analysis/` y los documentos de trabajo de los vídeos de `portfolio/video/<vídeo>/` (líneas argumentales, guion, storyboard y revisiones), que son para el usuario; los README de `portfolio/video/` siguen en inglés.
- Los comentarios del código y el **Javadoc**, en **español** (ADR 0036): todo lo público y protegido de `src/main/java` lleva comentario con sus `@param`, `@return` y `@throws` (lo exige Checkstyle en `./mvnw verify`); los tests no se documentan.
- La conversación con el usuario, los commits y los `@DisplayName` siguen en español.
- Textos para el usuario (ADR 0029): se escriben primero en español en `i18n/messages.properties` (idioma por defecto) y se traducen en los demás `messages_*.properties`; nunca texto fijo en el código ni en las plantillas. El dominio no traduce: sus excepciones llevan un código y argumentos, y traduce el adaptador de entrada. Los mensajes internos (`requireNonNull`, reconstitución, configuración, logs) siguen en español y no se traducen.
- Accesores estilo record (`id()`, `currentBalance()`), nunca `getX()`/`setX()` en el dominio.
- Los agregados se crean con métodos factoría estáticos (`CheckingAccount.open(...)`) y constructor privado; solo cambian de estado mediante métodos de negocio.
- Lenguaje ubicuo: usa los términos de `docs/dominio/glosario.md`. Si aparece un término nuevo, añádelo allí.

### Lombok y record: dónde sí y dónde no

| Librería | Sí | No |
| -------- | -- | -- |
| Lombok | `@RequiredArgsConstructor` (inyección por constructor) y `@Slf4j` fuera del dominio. `@Getter`/`@Setter` en formularios web. `@Builder` solo en builders de test | Cualquier anotación en `domain..` (ADR 0009): accesores y `equals`/`hashCode` por id se escriben a mano |
| `record` | Todos los objetos de datos: objetos de valor y eventos del dominio, commands, queries y vistas de `application`, peticiones y respuestas de los adaptadores. Validación y valores por defecto en el constructor compacto; se construyen con factorías estáticas con nombre (`Caller.customer(…)`, `DepositCommand.of(…)`) o el constructor canónico (ADR 0028) | Builders en código de producción. Immutables ya no se usa (ADR 0028) |

Lombok genera accesores JavaBean (`getX()`/`setX()`). Las reglas del dominio (solo JDK, sin Lombok, estado privado, sin setters) las comprueba ArchUnit en `./mvnw verify`: Lombok deja `@lombok.Generated` en el bytecode y la regla D1 lo rechaza (ADR 0026).

## Flujo de trabajo con issues

1. Las tareas son issues de GitHub (fuente de verdad), agrupadas por milestone de fase.
2. `/plan-feature <n>` genera el plan en `docs/plans/` y lo publica en la issue. No se implementa sin plan aprobado, salvo con `/advance-issues`: avanza por las issues abiertas en el orden más coherente sin esperar confirmación entre pasos y solo pregunta (con `AskUserQuestion` y opciones) cuando hace falta una decisión del usuario. En `docs/plans/` solo quedan los 5 planes más recientes; los anteriores están en el historial de git y en su issue.
3. `/implement-plan <n>` lo implementa en un worktree con TDD, un commit por tarea, y abre la PR contra la rama de la fase (`Monolithic` o `Hexagonal`), nunca contra `master`. Cuando el usuario pide una PR, Claude la fusiona en cuanto todos sus checks pasan en verde (paso 7 bis de `implement-plan`).
4. Commits con `/commit` (Conventional Commits en español).
5. **Back + web en la misma issue** (etiqueta `equipo`): `/implement-plan-team <n>`. Primero se acuerda el **contrato** (`docs/contracts/<slug>.md`: servicio, commands y vistas de `application`, errores y fragmento de OpenAPI) entre los agentes `backend-dev` y `web-dev`; se congela en un commit y cada uno implementa su lado en paralelo en su worktree. Nadie cambia el contrato por su cuenta (ADR 0007).

## Estado del proyecto

**Al empezar cada sesión, lee `docs/ia/estado-del-proyecto.md`**: punto exacto del trabajo, siguiente paso y acuerdos con el usuario. Es corto a propósito; sus anexos (`decisiones.md`, `pendientes.md`, `historial.md`) se leen solo cuando la tarea lo necesita. Toda PR que cierra una issue lo actualiza (el CI lo comprueba).

## Documentación (índice; léela solo cuando la tarea lo necesite)

- `docs/ia/arquitectura-ia.md`: qué pieza de Claude Code hace qué en este repo.
- `docs/arquitectura/fase-1-capas.md`, `docs/arquitectura/fase-2-hexagonal.md`: diseño objetivo de cada fase.
- `docs/adr/`: decisiones (ramas por fase, Lombok y record, Thymeleaf, Telegram…).
- `docs/dominio/glosario.md`: lenguaje ubicuo y reglas de negocio.
- `docs/api/openapi.yaml`: contrato REST (cuando exista). Cualquier cambio en la API lo actualiza.
- `docs/contracts/`: contratos back ↔ web acordados por funcionalidad.

## Restricciones

- No hagas push a `master` ni la uses como base de ninguna PR.
- No uses `git push --force`, `--no-verify` ni `git add -A`.
- No añadas dependencias fuera de las previstas (Lombok, Thymeleaf, Mockito, ArchUnit) sin justificarlo en un ADR.
- Los secretos (token de Telegram, `.env`) viven en `.claude/settings.local.json` o variables de entorno, nunca en el repositorio.
