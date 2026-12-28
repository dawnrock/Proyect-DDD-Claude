---
name: hexagonal-adapter
description: Crea un puerto (de entrada o de salida) y su adaptador en la arquitectura hexagonal (rama Hexagonal, fase 2), con su test y su cableado en config. Úsala cuando se pida añadir o cambiar un puerto, un adaptador de entrada (REST, web, CLI) o de salida (persistencia, eventos, servicio externo simulado), o conectar el hexágono con una tecnología. No aplica en la rama Monolithic.
argument-hint: <in|out> <nombre del puerto o adaptador> [tecnología]
allowed-tools: Read, Grep, Glob, Edit, Write, Bash(git branch:*), Bash(./mvnw:*)
---

Crea el puerto/adaptador pedido: $ARGUMENTS

## Antes de empezar

- Comprueba la rama con `git branch --show-current`. Si no es `Hexagonal` ni una rama de trabajo creada desde ella, detente: en la fase 1 (capas) no hay puertos.
- Repasa en `docs/arquitectura/fase-2-hexagonal.md` la estructura de paquetes y en qué lado del hexágono va el elemento.

## Reglas

| | Lado de entrada (driving) | Lado de salida (driven) |
| - | - | - |
| Quién inicia | El exterior (usuario, REST, CLI, test) | La aplicación necesita algo de fuera |
| Puerto | Interfaz en `application`, una por grupo de casos de uso (`AccountOpeningCommands`, `MoneyMovementCommands`, `SegmentReviewCommands`, `CheckingAccountQueries`) | Interfaz en `domain.model` (`CheckingAccountRepository`, `DomainEventPublisher`, `IncomeVerifier`, `ExchangeRateProvider`) |
| Adaptador | `adapter.in.<tecnología>`: **usa** el puerto y traduce la petición | `adapter.out.<tecnología>`: **implementa** el puerto |
| Datos | Recibe/devuelve DTOs propios (`record`, ADR 0028); nunca expone agregados | Traduce entre el modelo y la tecnología |

- Las dependencias apuntan siempre hacia el hexágono; los adaptadores no se conocen entre sí.
- Los adaptadores de salida son **package-private** salvo lo que necesite `config`.
- El cableado del núcleo está en `config` (`DomainConfiguration` y una configuración por funcionalidad, como `GeneralLedgerConfiguration`), no en el dominio. Un adaptador de salida es un `@Component`; si hay varios para el mismo puerto, los elige una propiedad (`@ConditionalOnProperty`, como los de `adapter.out.exchangerate`).
- Cada puerto de entrada lo implementa un único servicio `*Service` de `application` (`AccountOpeningService`, `MoneyMovementService`…), que construye `config`. Un caso de uso nuevo va al puerto de su grupo o a uno nuevo con su servicio (#174). Los adaptadores de entrada reciben solo los puertos que usan, nunca el servicio: lo comprueba `HexagonalArchitectureTests`.
- Los adaptadores simulados de `src/main` (agencia tributaria, tipos de cambio) llevan el prefijo `Fake` y lo indican en su Javadoc. Los `InMemory*` son dobles de prueba y viven en `src/test`: la persistencia real es JPA (ADR 0019).
- Un adaptador de entrada traduce los errores con `ErrorMessages` y el idioma de la petición; ningún texto para el usuario va fijo en el código ni en las plantillas (ADR 0029).
- Todo lo público y protegido lleva Javadoc en español (ADR 0036). Si el adaptador es una llamada externa, un secreto o un límite de confianza nuevo, actualiza `docs/arquitectura/threat-model.md` (ADR 0030).

## Procedimiento

1. Crea el puerto a partir de `templates/Port.java.template` en el paquete que indica la tabla.
2. Crea el adaptador con `templates/OutputAdapter.java.template` o `templates/RestInputAdapter.java.template`.
3. Escribe el test del adaptador **sin el hexágono**: los de entrada con `@WebMvcTest`, la seguridad real (`@Import` de su configuración y un usuario de prueba) y el puerto simulado con Mockito (`templates/RestInputAdapterTests.java.template`); los de salida contra el contrato del puerto.
4. Cablea en `config` si hace falta y ejecuta `./mvnw verify`: `HexagonalArchitectureTests` debe pasar.
