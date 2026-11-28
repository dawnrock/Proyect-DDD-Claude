# Script · Hexagonal architecture in action

Storyline **A · One transfer, three doors** (`STORYLINES.md`). Narration and on-screen text in Spanish (#189); the rest of this file in English. Storyline A picked by the user on 2026-11-28 (B goes to video 2, #191). Status: **draft, waiting for the user's approval** (plan task T4).

- **One idea:** cambia la tecnología del borde; el núcleo sigue igual.
- **Length:** about 400 spoken words → about 2:40 at 150 words per minute. No cap (decided by the user on 2026-11-28); the draft voice will give the real length.
- **Rule:** the on-screen text never repeats the narration word for word; it labels what is drawn.

## 0 · Hook

| Narration | On screen | From the repository |
| --------- | --------- | ------------------- |
| Grace le transfiere trescientos euros a Ada. Puede hacerlo desde la web, desde la API o desde una tarea automática. Por dentro, monA Bank hace exactamente lo mismo. Veamos por qué. | Card «Grace → Ada · 300,00 €»; the outline of a hexagon draws itself behind it | Demo accounts and the transfer Grace → Ada in `DomainModelRunner` |

## 1 · The hexagon

| Narration | On screen | From the repository |
| --------- | --------- | ------------------- |
| monA Bank sigue la arquitectura hexagonal. En el centro, el dominio: las cuentas corrientes y sus reglas. Alrededor, la aplicación, con sus puertos: contratos que dicen qué se le puede pedir al sistema y qué necesita para responder. Y fuera, los adaptadores: la tecnología. | The hexagon grows one ring per sentence: `domain`, `application` with port sockets, an empty ring of adapters | `domain.model`, `domain.service`, `application`, `adapter.in`, `adapter.out` (`docs/arquitectura/fase-2-hexagonal.md`) |

## 2 · Three doors, one port

| Narration | On screen | From the repository |
| --------- | --------- | ------------------- |
| Primera puerta: la web. Grace inicia sesión en Auth0, no en monA Bank, rellena la transferencia y htmx actualiza el saldo sin recargar la página. | Door «Web»: the slanted button «Entrar con Auth0», then the transfer form and the balance changing | `login.html` (`/oauth2/authorization/auth0`), `LinkedOidcUserService`, `TransferWebController` (htmx panel) |
| Segunda puerta: la API REST. La misma transferencia llega como un POST con un token de acceso de Auth0. El adaptador lo traduce al usuario de monA Bank. | Door «API REST»: `POST /api/transfers` · `Authorization: Bearer …` | `TransferController`, `Auth0AccessTokens` |
| Tercera puerta: la línea de comandos. En modo demo, un adaptador abre las cuentas de Ada, Grace y Alan y repite la misma operación. | Door «CLI»: the log line `[demo] Transferir · … → … · 300.00 EUR` | `DomainModelRunner` (profile `demo`) |
| Las tres puertas construyen el mismo comando y llaman al mismo puerto de entrada. | The three paths merge into one socket: `TransferCommand` → `MoneyMovementCommands` | `TransferCommand`, `MoneyMovementCommands.transfer` |
| Hay una cuarta puerta sin nadie detrás: cada madrugada, el reloj pide la revisión de segmentos. | Door «Programado» with a clock at 03:00 | `SegmentReviewScheduler` → `SegmentReviewCommands` |
| Y la seguridad vive en el borde. Auth0 y la política de seguridad de contenidos están en los adaptadores; la aplicación ni siquiera conoce Spring Security, y una regla lo comprueba en cada build. | A thin turquoise ring around the doors, labelled «Auth0 · CSP»; the rule name appears once | `ContentSecurityPolicies`, `theApplicationDoesNotDependOnSpringSecurity` |

## 3 · The core decides

| Narration | On screen | From the repository |
| --------- | --------- | ------------------- |
| Dentro, decide el dominio. El servicio de transferencias carga las dos cuentas, y cada cuenta protege sus propias reglas. | The transfer reaches the centre: `MoneyTransferService` between two `CheckingAccount` cards | `MoneyMovementService`, `MoneyTransferService`, `CheckingAccount` |
| Cuando Alan intenta retirar mil euros con doscientos en la cuenta, la retirada queda rechazada y el saldo no se mueve. | Alan's card: «Retirar 1.000,00 €» struck through in coral, the balance «200,00 €» unchanged | `WithdrawalRejected`; demo: Alan opens with 250 €, withdraws 50 € and then 1,000 € |

## 4 · Interchangeable outputs

| Narration | On screen | From the repository |
| --------- | --------- | ------------------- |
| Para guardar, el dominio solo conoce un puerto. En producción lo implementa JPA sobre PostgreSQL, en Neon; en local, H2; y en los tests, un doble en memoria. El núcleo no nota la diferencia. | The output socket `CheckingAccountRepository`; three plugs swap in turn: «PostgreSQL · Neon», «H2», «En memoria» | `JpaCheckingAccountRepository` (JPA + Flyway), `InMemoryCheckingAccountRepository` |
| Los eventos del dominio salen por otro puerto a una tabla outbox, en la misma transacción, y un relay los entrega después. | Socket `DomainEventPublisher` → «outbox» → relay | `OutboxDomainEventPublisher`, `OutboxRelay` (ADR 0021) |
| Y para saber si un cliente tiene ingresos altos, el dominio pregunta a una agencia tributaria, aquí simulada. | Socket `IncomeVerifier` → «Agencia tributaria (simulada)» | `IncomeVerifier`, `FakeTaxAgencyIncomeVerifier` |

## 5 · The proof

| Narration | On screen | From the repository |
| --------- | --------- | ------------------- |
| La prueba: el inicio de sesión con Auth0, el alta, los tokens de la API y la política de seguridad llegaron en cinco pull requests. Ninguna cambió un solo archivo del dominio ni de la aplicación. | Five PR chips flow into the adapter ring; a counter in Tektur: «Archivos del núcleo cambiados: 0» | PRs #200, #201, #202, #203 and #216: `git diff --name-only` of each merge over `domain` and `application` is empty |
| Y para que siga así, veintiuna reglas de ArchUnit comprueban en cada build que todas las dependencias apuntan hacia el hexágono. | The arrows of the hexagon point inwards; «21 reglas · ArchUnit» | `HexagonalArchitectureTests` (21 rules), `DomainIsolationTests` |

## 6 · Closing

| Narration | On screen | From the repository |
| --------- | --------- | ------------------- |
| Cambia la tecnología del borde; el núcleo sigue igual. Esto es monA Bank. | The one idea in one line; then the logo and «Java 21 · Spring Boot 4.2 · DDD · Hexagonal · Auth0» and the repository link | `pom.xml`, `CLAUDE.md` |

## Changes from the plan

- The web door shows a **transfer** instead of a deposit, so the same example travels through every door (the plan's T8 named a deposit with htmx; `TransferWebController` also answers with htmx).
- The input block has no fixed time: it takes what its six lines need.
