# Análisis técnico

> **Excepción de idioma:** este documento está en castellano a petición del usuario, como excepción a la convención de escribir la documentación en inglés. No se traduce.

> Estado de la rama `Hexagonal` (fase 2, puertos y adaptadores) a 28 de diciembre de 2026. Para cada tecnología: qué es, dónde se usa y **por qué** está en el proyecto. El detalle de cada decisión está en su ADR. `Monolithic` tiene su propia versión de este análisis, para la fase 1.

## 1. Resumen de tecnologías

Las versiones exactas están en `pom.xml` y en `ci.yml`. Dependabot propone cada semana las de Maven y las de las acciones de GitHub; las herramientas del CI, Motion, las fuentes y Swagger UI se suben a mano.

| Área | Tecnología | Ámbito |
| ---- | ---------- | ------ |
| Lenguaje | Java 21 | — |
| Framework | Spring Boot 4.2 (padre `spring-boot-starter-parent`) | — |
| Web | Spring MVC + Thymeleaf | compile |
| Frontend | Bootstrap 5.3, htmx 2.0 e iconos Lucide, servidos como WebJars (`webjars-locator-lite`); Motion y las fuentes Tektur y Sora, copiadas en `static/vendor` | compile |
| JSON | Jackson 3 (`tools.jackson.databind`) | compile |
| Validación | Bean Validation | compile |
| Seguridad | Spring Security, con el cliente OAuth2 (web) y el servidor de recursos OAuth2 (API); Auth0 como proveedor de identidad | compile |
| Datos | Spring Data JPA (Hibernate) + migraciones Flyway | compile |
| Base de datos | PostgreSQL en Neon (producción); H2 en memoria y su consola (local y tests) | runtime |
| Operación | Spring Boot Actuator | compile |
| Tareas programadas | `@Scheduled` de Spring | compile |
| Código repetitivo | Lombok, fuera del dominio | optional, procesador de anotaciones |
| Tests | JUnit 5, test slices de Spring Boot, Mockito, Spring Security Test | test |
| Tests de arquitectura | ArchUnit | test |
| Análisis estático | Checkstyle, PMD/CPD y SpotBugs con Find Security Bugs | build |
| Desarrollo | Spring Boot DevTools | runtime, optional |
| Build | Maven + Maven Wrapper (`mvnw`) | — |
| Contrato de la API | OpenAPI 3 (`docs/api/openapi.yaml`): Redocly CLI, oasdiff y Schemathesis | CI |
| CI | GitHub Actions + scripts de Node | CI |
| Despliegue | `Dockerfile` + Render, con la base de datos en Neon | [guía](../deploy/render.md) |
| Servicios externos | Auth0 (identidad), Frankfurter (tipos de cambio del BCE), Telegram (avisos de seguridad y de eventos sin entregar) | producción |
| Herramientas de IA | Claude Code (skills, agentes, hooks y revisión en el CI) | proceso de desarrollo |

Añadir una dependencia que no esté prevista en `CLAUDE.md` exige un ADR.

## 2. Arquitectura (fase 2)

```
   adaptadores de entrada                 hexágono                    adaptadores de salida
┌───────────────────────┐   ┌─────────────────────────────────────┐   ┌──────────────────────────┐
│ adapter.in.web        │   │ application                         │   │ adapter.out.persistence  │
│ adapter.in.rest       │──▶│   puertos de entrada:               │   │   JPA: cuentas, clientes,│
│ adapter.in.cli        │   │   *Commands y *Queries              │   │   cotizaciones, asientos │
│ adapter.in.scheduler  │   │   un servicio por grupo de casos    │◀──│ adapter.out.event        │
│ adapter.in (soporte:  │   │   puertos de salida de aplicación   │   │   outbox                 │
│  seguridad, alta,     │   │ domain.model (+ puertos de salida)  │   │ adapter.out.exchangerate │
│  límites, idioma)     │   │ domain.service                      │   │ adapter.out.taxagency    │
└───────────────────────┘   └─────────────────────────────────────┘   │ adapter.out.telegram     │
                                                                      └──────────────────────────┘
                 config: construye el hexágono y le entrega los adaptadores por sus puertos
```

- **Las dependencias apuntan siempre hacia el hexágono** ([ADR 0006](../adr/0006-hexagonal-architecture.md)). Los adaptadores de entrada llaman a los puertos de entrada y, del dominio, solo conocen sus errores. Los de salida implementan los puertos que necesita el hexágono, y nadie los ve desde fuera.
- **Dos excepciones, en el soporte de `adapter.in`:** el alta usa el puerto de salida `UnitOfWork`, para guardar el cliente y su usuario a la vez, y los eventos de seguridad usan `SecurityAlerts`.
- **El núcleo no tiene anotaciones de Spring:** lo construyen las clases de `config`. La única excepción es `@EventListener` en `application.listener`.
- Cada regla del diagrama es un test de ArchUnit (sección 5). Diseño completo en [`fase-2-hexagonal.md`](../arquitectura/fase-2-hexagonal.md) y comparación con la fase 1 en [`comparativa-capas-hexagonal.md`](../arquitectura/comparativa-capas-hexagonal.md).

**Puertos de entrada**, por grupos de casos de uso:

| Puerto | Servicio | Qué ofrece |
| ------ | -------- | ---------- |
| `AccountOpeningCommands` | `AccountOpeningService` | Abrir cuentas, alta de clientes, otra cuenta, nuevo IBAN |
| `MoneyMovementCommands` | `MoneyMovementService` | Ingresar, retirar y transferir |
| `ForeignCurrencyDepositCommands` | `ForeignCurrencyDepositService` | Cotizar un ingreso en otra divisa y canjear la cotización |
| `SegmentReviewCommands` | `AccountSegmentReviewService` | Revisión diaria de segmentos |
| `CheckingAccountQueries` | `CheckingAccountQueryService` | Listar y consultar cuentas |
| `GeneralLedgerCommands` y `GeneralLedgerQueries` | `GeneralLedgerService` | Asientos manuales, anulaciones y resumen del libro mayor |
| `RevaluationCommands` | `RevaluationService` | Revalorizar la posición en divisa |
| `FailedEventQueries`, `FailedEventCommands` | `FailedEventService` | Ver y reintentar los eventos sin entregar |

**Puertos de salida:**

| Puerto | Vive en | Lo implementa |
| ------ | ------- | ------------- |
| `CheckingAccountRepository`, `CustomerRepository`, `CurrencyQuoteRepository`, `JournalEntryRepository` | `domain.model` | Los adaptadores `Jpa*` de `adapter.out.persistence` |
| `AccountNumberSequence` | `domain.model` | `DatabaseAccountNumberSequence` (secuencia de la base de datos) |
| `DomainEventPublisher` | `domain.model` | `OutboxDomainEventPublisher` |
| `ExchangeRateProvider` | `domain.model` | `FrankfurterExchangeRateProvider` en producción; `FakeExchangeRateProvider`, con una tabla fija, en local y en los tests |
| `IncomeVerifier` | `domain.model` | `FakeTaxAgencyIncomeVerifier` (simulado) |
| `AccountOwnershipRepository`, `CustomerOwnershipRepository` | `application` | Los adaptadores `Jpa*` |
| `UnitOfWork` | `application` | `TransactionalUnitOfWork` |
| `SecurityAlerts`, `DeliveryAlerts` | `application` | `TelegramSecurityAlerts`, `TelegramDeliveryAlerts` |
| `FailedEvents` | `application` | `OutboxFailedEvents` |

Los de `application` están ahí porque la identidad del usuario, el límite de un caso de uso, los avisos y la entrega de los eventos no son cosa del dominio.

## 3. Lenguaje y framework

### Java 21

- Los **records** son el único mecanismo para los objetos de datos (sección 4): inmutables, con igualdad por valor y con el constructor compacto como sitio natural para validar.
- **Pattern matching en `instanceof`** en los `equals` escritos a mano de las entidades.
- El dominio solo usa el JDK (`BigDecimal`, `Currency`, `UUID`, `Instant`), lo que lo mantiene independiente del framework.

### Spring Boot 4.2

Aporta la inyección de dependencias, el Tomcat embebido, la autoconfiguración y los test slices. Se usa **solo en el borde**: controladores, adaptadores de salida y `config`.

### Spring MVC + Thymeleaf ([ADR 0005](../adr/0005-thymeleaf.md)) y frontend ([ADR 0016](../adr/0016-web-frontend-libraries.md))

- Las páginas se generan en el servidor. **Por qué:** es la mejor integración con Spring, sin un proyecto de frontend aparte ni Node en el build.
- **Mejora progresiva:** todo funciona sin JavaScript. Con él, htmx cambia solo la parte de la página que hace falta.
- Bootstrap da los componentes y la marca monA Bank se añade encima (ADR [0022](../adr/0022-brand-identity.md) y [0023](../adr/0023-brand-ui.md)).
- **WebJars:** las librerías son dependencias de Maven, así que Dependabot las ve. Motion y las fuentes se copian a mano porque no tienen WebJar.

### Persistencia: JPA, Flyway, PostgreSQL y H2 ([ADR 0019](../adr/0019-real-persistence.md))

- **Producción** (perfil `prod`): PostgreSQL en Neon. **Local y tests:** H2 en memoria, en modo PostgreSQL. Los datos de producción sobreviven a los reinicios; los locales no.
- El esquema lo crean las migraciones de `db/migration`; Hibernate solo comprueba que coincide.
- **Las entidades JPA no son las del dominio.** Viven en `adapter.out.persistence`, y unos *mappers* reconstruyen los agregados con `reconstitute(...)`, que solo puede llamar la persistencia. **Por qué:** el dominio no conoce `jakarta`.
- `TransactionalUnitOfWork` ejecuta cada unidad de trabajo en una transacción y bajo un cerrojo justo: si algo falla, esa unidad no guarda nada, y dos operaciones no se pisan. Casi todos los casos de uso son una sola unidad; la revisión del segmento antes de un cargo y cada divisa de una revalorización van en la suya. El cerrojo vale para **una sola instancia**.
- La base de datos repite las unicidades importantes (número de cuenta, documento, usuario, origen de cada asiento) como última defensa.

### Jackson 3 y Bean Validation

- Las peticiones y respuestas REST son `record`, que Jackson 3 lee y escribe sin configuración.
- Las peticiones REST y los formularios web aplican las mismas restricciones, con los patrones declarados en los commands. Un dato no válido no llega al dominio: la API responde **400**, con un mensaje por campo, y la web vuelve a mostrar el formulario con el error. Los commands vuelven a validar al construirse.

### Spring Security

Hay dos `SecurityFilterChain`:

| | Web (`WebSecurityConfig`) | API (`ApiSecurityConfig`) |
| --- | --- | --- |
| Identificación | Sesión con cookie | Token Bearer (JWT), sin sesión ([ADR 0015](../adr/0015-jwt-bearer-api.md)) |
| CSRF | Activo | No hace falta: no hay cookie |
| Producción | Solo Auth0 | Solo tokens de Auth0 |
| Local | Formulario con usuario y contraseña, y Auth0 si se configura | Tokens propios de `POST /api/auth/token`, y los de Auth0 si se configura |

- **Auth0** ([ADR 0024](../adr/0024-oauth2-oidc-auth0.md)): en producción nadie entra con contraseña local (`app.auth.local=false`). La identidad de Auth0 se vincula una vez a un usuario del banco.
- **Usuarios en la base de datos**, con la contraseña cifrada con BCrypt.
- **La sesión web caduca** a los 30 minutos sin actividad y, como mucho, a las 8 horas ([ADR 0008](../adr/0008-spring-security.md)).
- **Límites de intentos** de acceso, por usuario e IP y por IP ([ADR 0017](../adr/0017-login-attempt-limit.md)), de altas, por IP y en total ([ADR 0018](../adr/0018-sign-up-limit.md)), y por operación de dinero (ingreso, ingreso en divisa, retirada, transferencia, asiento manual y apertura), por usuario, por IP y en total ([ADR 0037](../adr/0037-operation-rate-limit.md)).
- **Cabeceras de seguridad** con una Content-Security-Policy estricta ([ADR 0025](../adr/0025-security-headers.md)).
- Spring comprueba los **roles en las URL**. De quién es cada cuenta lo decide la aplicación con un `Caller` sencillo, no `@PreAuthorize`: así la regla se prueba sin Spring.

### Tareas programadas

| Tarea | Cuándo | Qué hace |
| ----- | ------ | -------- |
| `SegmentReviewScheduler` | Cada día a las 3:00 | Revisa los segmentos que toquen |
| `GeneralLedgerRevaluationScheduler` | Cada día a las 17:00, hora de Madrid | Revaloriza la posición en divisa, cuando el BCE ya ha publicado sus tipos |
| `OutboxRelay` | Cada 2 segundos; limpieza a las 3:30 | Entrega los eventos pendientes, avisa por Telegram de los que agotan sus intentos y borra los publicados hace más de 7 días |

El reloj es un bean `Clock` que los tests sustituyen por uno que se puede adelantar.

### Internacionalización ([ADR 0029](../adr/0029-internationalization.md))

La web y los errores de la API están en español, inglés, catalán y euskera. Los textos viven en `i18n/messages*.properties`. **El dominio no traduce:** sus errores llevan un código y argumentos, y los traduce el adaptador de entrada (`ErrorMessages`).

### Actuator y DevTools

- Actuator expone `/actuator/health` y `/actuator/info`. El estado es público, y los detalles, solo para el administrador. Lo usa el despliegue para saber si la aplicación está arrancada.
- DevTools reinicia la aplicación al compilar durante `spring-boot:run`; no llega al JAR.

## 4. Objetos de datos y código generado

La regla es «código generado fuera del dominio, código escrito a mano dentro» ([ADR 0009](../adr/0009-domain-without-lombok.md)).

### `record` ([ADR 0028](../adr/0028-records-for-data-carriers.md))

Son `record` los objetos de valor y los eventos del dominio, los commands y las vistas de `application`, y las peticiones y respuestas de la API. Se construyen con factorías con nombre (`Caller.customer(…)`, `DepositCommand.of(…)`) o con el constructor. Los del dominio y los commands se validan en el constructor compacto, así que nunca existe uno no válido; las peticiones de la API las valida Bean Validation al llegar.

El proyecto empezó usando Immutables para los commands, las vistas y las respuestas. Se quitó porque los `record` hacen lo mismo sin generar código ni añadir una dependencia.

### Lombok

| Dónde | Anotación | Por qué |
| ----- | --------- | ------- |
| Adaptadores y soporte de seguridad | `@RequiredArgsConstructor` | Inyección por constructor de los campos `final`. Los servicios de aplicación no la usan: los construye `config` |
| Adaptadores, consumidores de eventos y los dos servicios del libro mayor | `@Slf4j` | Campo de log sin código repetitivo |
| Formularios web | `@Getter` y `@Setter` | Spring MVC y Thymeleaf enlazan los formularios al estilo JavaBean |
| Tests | `@Builder` | Constructores de datos de prueba, su único uso permitido |
| `domain..` | ninguna | Lombok deja `@lombok.Generated` en el bytecode y la regla del dominio lo rechaza ([ADR 0026](../adr/0026-domain-rules-in-archunit.md)). Los accesores y los `equals` se escriben a mano |

`LombokSetupTests` demuestra que el procesador genera código de verdad.

## 5. ArchUnit: la arquitectura como tests

ArchUnit lee el bytecode compilado y hace fallar el build cuando se incumple una regla. **Por qué:** la documentación no impide un import incorrecto; un test que falla en `./mvnw verify` sí, tanto a las personas como a los agentes de IA. Cada regla nueva se valida rompiéndola a propósito.

`HexagonalArchitectureTests`:

| Regla | Comprueba |
| ----- | --------- |
| `dependenciesPointTowardsTheHexagon` | `onionArchitecture()`: modelo, servicios de dominio, aplicación y un adaptador por tecnología |
| `inputPortsAreInterfaces`, `inputPortImplementationsAreApplicationServices`, `onlyConfigKnowsTheServicesBehindTheInputPorts` | Los puertos de entrada son interfaces, los implementan los servicios de `application` y solo `config` conoce a esos servicios |
| `outputAdaptersOnlyImplementPortsOfTheHexagon`, `outputAdaptersOnlyKnowApplicationThroughItsPorts` | Las interfaces propias que implementa un adaptador de salida son puertos, y no conoce más de `application` |
| `inputAdaptersOnlyKnowTheDomainErrors` | Del dominio, los adaptadores de entrada solo ven los errores que traducen (D4) |
| `webAndApiNeverShowAnExceptionMessage` | Al usuario le llega el texto traducido, nunca el mensaje interno de la excepción |
| `onlyAdapterOutKnowsTheOutputAdapters`, `nobodyOutsideAdapterInDependsOnAdapterIn`, `theAdapterInSupportDoesNotKnowTheAdapters` | Aislamiento entre adaptadores y del soporte común de `adapter.in` |
| `theCoreDoesNotDependOnSpring`, `onlyAdaptersAndConfigDependOnSpringWeb` | El hexágono no conoce Spring (salvo `@EventListener`), ni la web, ni los datos |
| `theApplicationDoesNotDependOnSpringSecurity`, `nobodyUsesMethodSecurity` | Las credenciales se quedan en los adaptadores de entrada |
| `theDomainOnlyDependsOnTheJdk`, `theDomainHasNoPublicSetters` | El dominio solo conoce el JDK (D1) y solo cambia por métodos de negocio |
| `dataCarriersAreRecords` | Son `record` los commands, las vistas y las peticiones y respuestas de la API, reconocidos por el final de su nombre |
| `onlyPersistenceReconstitutesAggregates` | Nadie más puede saltarse las reglas de apertura |
| `onlyTheEventAdapterPublishesToSpring` | Los eventos llegan a los consumidores solo a través del outbox |
| `nobodyDependsOnConfig`, `everyClassBelongsToTheHexagonOrAnAdapter` | `config` solo cablea; ninguna clase queda sin vigilar |

`DomainIsolationTests`: el dominio no depende de Spring ni de `jakarta`, y su estado es privado. `AdapterTestIsolationTests`, sobre los tests: ninguno de un adaptador de entrada levanta el contexto completo.

## 6. Estrategia de tests

| Nivel | Herramientas | Ejemplos |
| ----- | ------------ | -------- |
| Dominio | JUnit 5, sin Spring ni mocks | `CheckingAccountTests`, `TaxIdTests`, `CurrencyQuoteTests`, `JournalEntryTests`. El glosario dice qué test demuestra cada regla de negocio |
| Aplicación | JUnit 5 con dobles en memoria de los puertos | `MoneyMovementServiceTests`, `AccountOpeningServiceSignUpTests`, `GeneralLedgerServiceTests`, `MoneyMovementServiceConcurrencyTests` |
| Contratos de los puertos | Clases abstractas `*Contract` que heredan los tests del adaptador JPA **y** los del doble en memoria | `CheckingAccountRepositoryContract`, `JournalEntryRepositoryContract`, `UnitOfWorkContract` |
| Adaptadores de entrada | `@WebMvcTest`, `MockMvc`, `@MockitoBean` sobre los puertos | `AccountControllerTests`, `SignUpControllerTests`, `WebSecurityTests` |
| Contexto completo | `@SpringBootTest` | `DddLabApplicationTests`, `RealisticModeTests`, `GeneralLedgerEndToEndTests`, `SignUpAtomicityTests` |
| Arquitectura | ArchUnit | Sección 5 |
| API contra su contrato | Schemathesis, sobre el JAR arrancado | [ADR 0013](../adr/0013-contract-tests-schemathesis.md) |
| Scripts | `node:test` | `scripts/*.test.mjs` |

- **Por qué los contratos de los puertos:** los tests de aplicación usan dobles en memoria para ser rápidos. El contrato compartido demuestra que esos dobles se comportan como la base de datos.
- **Convenciones** (`src/test/CLAUDE.md`): nombres de método en inglés y `@DisplayName` en español que describe la regla. Mockito simula puertos o colaboradores de otra capa, nunca clases del dominio. Se trabaja con TDD estricto.

## 7. Contrato de la API y gestión de errores

- `docs/api/openapi.yaml` es el contrato REST. En el CI, Redocly comprueba su estilo, oasdiff exige subir la versión según lo que cambie ([ADR 0014](../adr/0014-contract-versioning.md)) y Schemathesis comprueba que la aplicación lo cumple.
- La API responde los errores como `ProblemDetail` (RFC 9457), con un código estable y el texto en el idioma de la petición:

| Error | Estado |
| ----- | ------ |
| Regla de negocio incumplida (`DomainException`) o usuario ocupado (`UsernameTakenException`) | 422 |
| Recurso inexistente o ajeno (`NotFoundException`) | 404 |
| Entrada no válida (validación, `IllegalArgumentException`) | 400 |
| Sin token o con uno no válido | 401 |
| Operación no permitida (`OperationNotAllowedException`) | 403 |
| Demasiados intentos de acceso, altas u operaciones de dinero | 429, con `Retry-After` |
| Proveedor de tipos de cambio o claves de Auth0 no disponibles | 503 |
| Fallo inesperado (`ApiUnexpectedErrorFilter`) | 500, sin ningún detalle interno |

- La web tiene su propio `WebExceptionHandler`, acotado a `adapter.in.web`, y páginas de error con la marca.
- Los contratos back ↔ web de cada funcionalidad están en `docs/contracts/` ([ADR 0007](../adr/0007-equipo-back-web-contrato-primero.md)).

## 8. Eventos, seguridad y observabilidad

- **Outbox** ([ADR 0021](../adr/0021-domain-event-outbox.md)): los eventos de dominio se guardan en la misma transacción que su agregado, y `OutboxRelay` los entrega después a los consumidores. **Por qué:** un evento no se pierde aunque la aplicación se pare a medias. La entrega es «al menos una vez», así que un consumidor puede recibir un evento repetido; el libro mayor lo tiene en cuenta y asienta cada uno una sola vez. Si un consumidor falla, hay cinco intentos repartidos en media hora (`app.events.outbox.retry-delays`: 10 s, 1 min, 5 min y 30 min), sin frenar a los eventos que van detrás. Cuando se agotan, avisa por Telegram, con un silencio de diez minutos entre avisos (`app.events.outbox.alert-silence`), y el administrador puede devolverlos a la cola desde el libro mayor.
- **Eventos de seguridad** ([ADR 0031](../adr/0031-security-events.md)): bloqueos, altas rechazadas, tokens no válidos y similares van a un log propio, sin datos personales. Si un tipo se repite 10 veces en 10 minutos, llega un aviso por Telegram.
- **Modelo de amenazas** ([ADR 0030](../adr/0030-threat-model.md)): [`threat-model.md`](../arquitectura/threat-model.md) recoge cada amenaza, cómo se cubre y qué riesgos se aceptan. Toda PR que toca seguridad lo actualiza.

## 9. Build, CI, despliegue y reglas del repositorio

- `./mvnw verify` es la definición de «terminado»: compila, ejecuta los tests y ArchUnit, y pasa el análisis estático ([ADR 0020](../adr/0020-static-analysis.md)). Checkstyle exige además el Javadoc en español ([ADR 0036](../adr/0036-javadoc-in-spanish.md)).
- `spring-boot:run` arranca con el perfil `demo`.
- **GitHub Actions.** `ci.yml` se ejecuta en cada push y cada PR de `Monolithic` y `Hexagonal`:

| Workflow | Qué hace |
| -------- | -------- |
| `ci.yml` · `dependency-review` | Rechaza una PR que añada una dependencia con una vulnerabilidad grave conocida |
| `ci.yml` · `verify` | Estado del proyecto actualizado, tests de los scripts, workflows seguros (acciones fijadas por SHA y sin expresiones en los scripts), análisis al día, contrato OpenAPI, `./mvnw verify`, Javadoc y Schemathesis. Avisa por Telegram si falla |
| `claude-code-review.yml` | Revisión automática de Claude en cada commit de una PR |
| `htmx-latest-check.yml` | Una vez al mes, mira si htmx 4 ya es la versión estable |

- **Dependabot** propone cada lunes las actualizaciones de Maven y de las acciones.
- **Despliegue:** el `Dockerfile` construye la imagen y cada rama es un servicio web en Render ([guía](../deploy/render.md)). El de `Hexagonal` usa los perfiles `demo` y `prod`, con los datos en Neon y los secretos en variables de entorno. La aplicación no arranca si falta alguno de los que exige `prod` o si queda la contraseña pública de la demo.
- **Ramas:** `master` y `Monolithic` están congeladas. `Hexagonal` es la rama por defecto y solo cambia por PR con `verify`, `dependency-review` y `claude-review-result` en verde; lo exige GitHub.

## 10. Herramientas de IA (Claude Code)

Parte del objetivo del proyecto es practicar un flujo de trabajo asistido por IA ([`arquitectura-ia.md`](../ia/arquitectura-ia.md), [ADR 0001](../adr/0001-arquitectura-ia-claude-code.md)):

| Pieza | Para qué |
| ----- | -------- |
| Skills `plan-feature`, `implement-plan`, `implement-plan-team` | Issue de GitHub → plan en `docs/plans/` → implementación con TDD → PR |
| Skill `advance-issues` | Avanza por las issues abiertas y solo pregunta cuando hace falta una decisión |
| Skills `ddd-building-block`, `hexagonal-adapter` | Plantillas y reglas para los bloques del dominio y para los puertos y adaptadores |
| Skills `security-watch`, `security-audit` | Vigilancia mensual de OWASP y de las dependencias; auditoría del código propio |
| Agentes `backend-dev`, `web-dev` | Implementación en paralelo de back y web contra un contrato congelado |
| Agentes `revisor-ddd`, `buscador-referencias` | Revisión de DDD y arquitectura antes de una PR; búsquedas amplias en el código |
| Hooks | Impiden leer la copia antigua del backlog y limpian los worktrees ya fusionados |
| `CLAUDE.md` + `estado-del-proyecto.md` | Reglas permanentes y estado actual para cada sesión |

**Por qué importan aquí las comprobaciones deterministas (ArchUnit, análisis estático, contrato, CI):** los agentes escriben mucho código, y la arquitectura solo es fiable si la hacen cumplir las herramientas, no la revisión a mano de cada línea.

## 11. Deuda técnica

- **Una sola instancia:** el cerrojo de la unidad de trabajo, las sesiones web y los contadores de los límites viven en memoria. Con varias instancias harían falta bloqueos en la base de datos y sesiones compartidas.
- **Las tareas programadas dependen de que la aplicación esté despierta.** En el plan gratuito de Render, el servicio se duerme sin uso y las pasadas perdidas no se recuperan. Además, la revisión de las 3:00 usa la hora del servidor, no la de Madrid.
- **Los tests usan H2, no PostgreSQL.** El modo de compatibilidad se acerca, pero no es lo mismo.
- **El resumen del libro mayor** lee todos los asientos y todas las cuentas. Con muchos habría que calcularlo en la base de datos.
- **Un fallo de la agencia tributaria** abortaría la retirada o la transferencia que provocó la revisión, y la pasada diaria entera. Hoy no ocurre, porque es simulada.
- `Transaction.occurredOn` usa la hora del sistema y no el bean `Clock`, así que los tests adelantan el reloj en vez de fechar los movimientos.

Los avisos vivos de cada issue están en [`pendientes.md`](../ia/pendientes.md).
