# Guion · Arquitectura hexagonal en acción

Línea argumental **A · Una transferencia, tres puertas** (`STORYLINES.md`), elegida por el usuario el 28-11-2026; la B pasa al vídeo 2 (#191). Estado: **aprobado por el usuario el 28-11-2026** (tarea T4 del plan).

- **La idea:** fuera pueden cambiar las tecnologías, pero dentro el núcleo sigue igual.
- **Duración:** unas 400 palabras habladas → unos 2:40 a 150 palabras por minuto. Sin tope (decisión del usuario del 28-11-2026); la voz de borrador dará la duración real.
- **Regla:** el texto en pantalla nunca repite la narración palabra por palabra; etiqueta lo que se dibuja.

## 0 · Gancho

| Narración | En pantalla | Del repositorio |
| --------- | ----------- | --------------- |
| Una transferencia puede llegar desde la web, desde la API o desde una tarea automática. Por dentro, monA Bank hace exactamente lo mismo. Veamos por qué. | Tarjeta «Transferencia» con `TransferCommand` debajo; detrás se dibuja el contorno de un hexágono | `TransferCommand`; la web, la API y la tarea programada como entradas |

## 1 · El hexágono

| Narración | En pantalla | Del repositorio |
| --------- | ----------- | --------------- |
| monA Bank sigue la arquitectura hexagonal. En el centro, el dominio: las cuentas corrientes y sus reglas. Alrededor, la aplicación, con sus puertos: contratos que dicen qué se le puede pedir al sistema y qué necesita para responder. Y fuera, los adaptadores: la tecnología. | El hexágono crece un anillo por frase: `domain`, `application` con los enchufes de los puertos y un anillo vacío para los adaptadores | `domain.model`, `domain.service`, `application`, `adapter.in`, `adapter.out` (`docs/arquitectura/fase-2-hexagonal.md`) |

## 2 · Tres puertas, un puerto

| Narración | En pantalla | Del repositorio |
| --------- | ----------- | --------------- |
| Primera puerta: la web. El cliente inicia sesión en Auth0, no en monA Bank, rellena la transferencia y htmx actualiza el saldo sin recargar la página. | Puerta «Web»: el botón inclinado «Entrar con Auth0», luego el formulario de transferencia y el saldo que se actualiza | `login.html` (`/oauth2/authorization/auth0`), `LinkedOidcUserService`, `TransferWebController` (panel con htmx) |
| Segunda puerta: la API REST. La misma transferencia llega como un POST con un token de acceso de Auth0. El adaptador lo traduce al usuario de monA Bank. | Puerta «API REST»: `POST /api/transfers` · `Authorization: Bearer …` | `TransferController`, `Auth0AccessTokens` |
| Tercera puerta: la línea de comandos. En modo demo, un adaptador abre unas cuentas de prueba y repite la misma operación. | Puerta «Terminal»: las líneas de log `[demo] Abrir cuenta · …` y `[demo] Transferir · … · aprobada` | `DomainModelRunner` (perfil `demo`) |
| Las tres puertas construyen el mismo comando y llaman al mismo puerto de entrada. | Los tres caminos se juntan en un solo enchufe: `TransferCommand` → `MoneyMovementCommands` | `TransferCommand`, `MoneyMovementCommands.transfer` |
| Hay una cuarta puerta sin nadie detrás: cada madrugada, el reloj pide la revisión de segmentos. | Puerta «Programado» con un reloj a las 03:00 | `SegmentReviewScheduler` → `SegmentReviewCommands` |
| Y la seguridad vive en el borde. Auth0 y la política de seguridad de contenidos están en los adaptadores; la aplicación ni siquiera conoce Spring Security, y una regla lo comprueba en cada build. | Un anillo fino turquesa alrededor de las puertas, con la etiqueta «Auth0 · CSP»; el nombre de la regla aparece una vez | `ContentSecurityPolicies`, `theApplicationDoesNotDependOnSpringSecurity` |

## 3 · El núcleo decide

| Narración | En pantalla | Del repositorio |
| --------- | ----------- | --------------- |
| Dentro, decide el dominio. El servicio de transferencias carga las dos cuentas, y cada cuenta protege sus propias reglas. | La transferencia llega al centro: `MoneyTransferService` entre dos tarjetas `CheckingAccount`, «Origen» y «Destino», que registran `MoneyWithdrawn` y `MoneyDeposited` | `MoneyMovementService`, `MoneyTransferService`, `CheckingAccount` |
| Si una retirada deja la cuenta por debajo de lo permitido, el dominio la rechaza y el saldo no se mueve. | Una tarjeta de cuenta: «Retirada» tachada en coral y la barra del saldo quieta | `WithdrawalRejected` («se ha rechazado una retirada porque dejaría la cuenta por debajo de lo permitido; el saldo no cambia») |

## 4 · Salidas intercambiables

| Narración | En pantalla | Del repositorio |
| --------- | ----------- | --------------- |
| Para guardar, el dominio solo conoce un puerto. En producción lo implementa JPA sobre PostgreSQL, en Neon; en local, H2; y en los tests, un doble en memoria. El núcleo no nota la diferencia. | El enchufe de salida `CheckingAccountRepository`; tres clavijas se turnan: «PostgreSQL · Neon», «H2», «En memoria» | `JpaCheckingAccountRepository` (JPA + Flyway), `InMemoryCheckingAccountRepository` |
| Los eventos del dominio salen por otro puerto a una tabla outbox, en la misma transacción, y un relay los entrega después. | Enchufe `DomainEventPublisher` → «outbox» → relay | `OutboxDomainEventPublisher`, `OutboxRelay` (ADR 0021) |
| Para saber si un cliente tiene ingresos altos, el dominio pregunta a una agencia tributaria simulada. Y si un ataque se repite, la aplicación avisa por otro puerto, y Telegram lo entrega. | Enchufe `IncomeVerifier` → «Agencia tributaria (simulada)» | `IncomeVerifier`, `FakeTaxAgencyIncomeVerifier` |

## 5 · La prueba

| Narración | En pantalla | Del repositorio |
| --------- | ----------- | --------------- |
| Otro ejemplo de la abstracción de la arquitectura es la seguridad. Hemos añadido el inicio de sesión con Auth0, el alta, los tokens de la API y la política de seguridad sin cambiar un solo archivo del dominio ni de la aplicación. | Cuatro fichas con los cambios («Acceso con Auth0», «Alta con Auth0», «Tokens en la API», «CSP») entran por el borde; un contador en Tektur: «Archivos del núcleo cambiados: 0» | Comprobado con el `git diff` de cada merge de esos cambios sobre `domain` y `application` (vacío); el vídeo no cita las PR |
| Y para que siga así, las reglas de ArchUnit comprueban en cada build que todas las dependencias apuntan hacia el hexágono. | Las flechas del hexágono apuntan hacia dentro; «21 reglas · ArchUnit» | `HexagonalArchitectureTests` (21 reglas), `DomainIsolationTests` |

## 6 · Cierre

| Narración | En pantalla | Del repositorio |
| --------- | ----------- | --------------- |
| Fuera pueden cambiar las tecnologías, pero dentro el núcleo sigue igual. | La idea en dos líneas sobre el hexágono mientras la música rompe; acabada la frase, todo se funde al fondo y aparece el logo de monA Bank en el centro, que se desvanece con la música. Sin stack ni enlace | `pom.xml`, `CLAUDE.md` |

## Cambios respecto al plan

- Sin datos de prueba (usuario, 28-11-2026): ni nombres de clientes de la demo ni importes; el vídeo explica los pasos y los servicios que se llaman.
- Sin números de PR (usuario, 28-11-2026): la prueba dice que el proyecto cambió sin tocar el hexágono y nombra los cambios.
- Música (usuario, 30-11-2026): «Epic Hip Hop», de Rockot (Pixabay), de principio a fin. El vídeo arranca justo después del primer golpe del tema, el bajón acompaña las salidas, la prueba y ArchUnit, y el segundo golpe cae al empezar la frase final. Antes del golpe la música va nivelada y unos 11-13 dB por debajo de la voz. El cierre dura 11 s más y termina con el logo de monA Bank desvaneciéndose, sin stack ni enlace.
- Narración final (usuario, 30-11-2026): grabada por bloques; cambian las frases 13, 14 y 16 (la 14 presenta la seguridad como «otro ejemplo de la abstracción de la arquitectura»), y la idea final pasa a ser «Fuera pueden cambiar las tecnologías, pero dentro el núcleo sigue igual.»

- La puerta web enseña una **transferencia** en lugar de un ingreso, para que el mismo ejemplo recorra todas las puertas (la tarea T8 del plan hablaba de un ingreso con htmx; `TransferWebController` también responde con htmx).
- El bloque de entradas no tiene un tiempo fijo: dura lo que necesiten sus seis frases.
- Cierre (usuario, 28-11-2026): se quita «Esto es monA Bank» y el logo grande final. Sonaba a anuncio, y lo que se enseña es una arquitectura, no un producto. El vídeo termina en la idea; el logo queda pequeño en la esquina durante todo el vídeo.
