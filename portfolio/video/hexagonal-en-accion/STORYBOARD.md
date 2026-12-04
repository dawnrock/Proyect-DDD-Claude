---
format: 1920x1080
duration: 160s
message: Fuera pueden cambiar las tecnologías, pero dentro el núcleo sigue igual.
arc: Gancho → El hexágono → Tres puertas, un puerto → El núcleo decide → Salidas intercambiables → La prueba → Cierre
audience: reclutadores y equipos técnicos que visitan el portfolio del autor
mode: collaborative
---

# Storyboard · Arquitectura hexagonal en acción

Documento de trabajo (en español, decisión del usuario del 28-11-2026). Sigue el formato `STORYBOARD.md` de HyperFrames para que su CLI lo lea. Cada fotograma clave corresponde a una frase del guion aprobado (`script.md`). Las duraciones salen de las palabras de cada frase a 150 por minuto; la voz de borrador las ajustará (`timing.json`).

Estado: **aprobado por el usuario el 28-11-2026** (tarea T5 del plan), con el cierre sin «Esto es monA Bank» ni logo grande. Revisado con la skill `design:design-critique` el 28-11-2026: tamaños mínimos para móvil, iconos en el gancho, menos texto en el fotograma 2 y «Terminal» en lugar de «CLI».

## Reglas de composición (valen para todo el vídeo)

- **Un único encuadre que se recompone:** el hexágono vive en el centro (unos 620 px de ancho) y no sale nunca de la pantalla. Las **entradas**, a la izquierda; las **salidas**, a la derecha, como en los diagramas de puertos y adaptadores.
- **Anillos del hexágono:**
  - dominio en el centro, relleno `#2b3035`;
  - aplicación alrededor, con los puertos como pequeños enchufes en sus lados;
  - adaptadores fuera, como paralelogramos inclinados 12,4° (la A del logo).
- **Color con significado:**
  - turquesa `#1fc8b0`, el camino que sale bien y el dinero que entra;
  - coral `#f0545c`, el rechazo y el dinero que sale;
  - gris `#8b949c`, lo neutro o lo que todavía no actúa.
- **Tipos:**
  - Tektur, para los títulos de cada bloque y las cifras;
  - Sora, para las etiquetas;
  - JetBrains Mono, para el código (siempre copiado del repositorio).
- **Subtítulos** incrustados abajo, dentro del 80 % seguro, en Sora a 48 px sobre una banda `#212529` al 85 %. Nunca tapan el código.
- **Lectura en móvil** (en un móvil el vídeo se ve al 20 % de su tamaño):
  - lo que hay que leer, mínimo 44 px;
  - el código, 40 px y como mucho 2 líneas por fotograma;
  - los nombres de clase en gris son textura (34 px): nunca hace falta leerlos para entender el vídeo;
  - el gris `#5b636b`, solo en líneas, nunca en texto.
- **Movimiento:** cada pieza aparece cuando la voz la nombra, en la segunda mitad de su frase; entradas con `power3.out` de unos 0,5 s; nada se mueve sin motivo.
- **Marca:** el logo horizontal, pequeño (unos 220 px de ancho) y al 70 % de opacidad, en la esquina superior izquierda durante todo el vídeo, dentro del 90 % seguro. Es la única aparición del logo: el cierre no lo repite (decisión del usuario del 28-11-2026).
- **Sonido:** la voz manda. Música de fondo «Epic Hip Hop» (Rockot, Pixabay) de principio a fin: nivelada y baja bajo la voz, con el bajón del tema en las salidas, la prueba y ArchUnit, y su segundo golpe al empezar la frase final.

## Frame 1 — Gancho

- duration: 11s
- scene: La tarjeta «Transferencia» entra y detrás se dibuja el contorno del hexágono.
- voiceover: Una transferencia puede llegar desde la web, desde la API o desde una tarea automática. Por dentro, monA Bank hace exactamente lo mismo. Veamos por qué.
- reads: la tarjeta de la transferencia (0-3s); el contorno del hexágono (5-9s); «¿por qué?» queda en el aire (9-11s)
- sound: entra la voz sobre silencio; un clic al posarse la tarjeta

El fotograma 0 ya enseña la tarjeta (la miniatura del vídeo nunca es negra). La tarjeta es un paralelograma turquesa con «Transferencia» en Tektur y, debajo, `TransferCommand` en mono: sin nombres de clientes ni importes (decisión del usuario del 28-11-2026: se explican los pasos y los servicios, no los datos de prueba). Con «desde la web, desde la API o desde una tarea automática», aparecen a la izquierda tres iconos pequeños con su etiqueta (un navegador, unas llaves `{}`, un reloj), donde luego estarán las puertas. Al final la tarjeta se encoge y se aparca arriba: viajará por todo el vídeo.

## Frame 2 — El hexágono

- duration: 18s
- scene: El hexágono crece anillo a anillo: dominio, aplicación con sus puertos, adaptadores.
- voiceover: monA Bank sigue la arquitectura hexagonal. En el centro, el dominio: las cuentas corrientes y sus reglas. Alrededor, la aplicación, con sus puertos: contratos que dicen qué se le puede pedir al sistema y qué necesita para responder. Y fuera, los adaptadores: la tecnología.
- reads: «dominio» en el centro (3-7s); «aplicación» y sus enchufes (7-14s); el anillo de adaptadores (14-18s)
- sound: un roce suave al cerrarse cada anillo

Etiquetas, cada una al nombrarse: «Dominio» (Tektur) con debajo `domain` (mono, gris, textura); «Aplicación» con `application`; enchufes de entrada en el lado izquierdo y de salida en el derecho; «Adaptadores» sin paquetes: la izquierda (entradas) y la derecha (salidas) ya lo explican.

## Frame 3 — Puerta web

- duration: 10s
- scene: A la izquierda se abre la puerta «Web»: «Entrar con Auth0», el formulario y el saldo que cambia.
- voiceover: Primera puerta: la web. El cliente inicia sesión en Auth0, no en monA Bank, rellena la transferencia y htmx actualiza el saldo sin recargar la página.
- reads: la puerta «Web» (0-2s); el botón «Entrar con Auth0» (2-5s); el formulario y el saldo que se actualiza (6-10s)
- sound: clic al abrirse la puerta

La puerta es un paralelogramo en el anillo exterior, arriba a la izquierda. Junto a ella, una ventana de navegador pequeña y estilizada, con los colores reales de la web: el botón inclinado turquesa «Entrar con Auth0» y después el panel de transferencia (cuenta de destino e importe como campos vacíos) y el saldo que se actualiza sin recargar. La tarjeta de la transferencia entra por la puerta y se detiene en el enchufe.

## Frame 4 — Puerta API REST

- duration: 10s
- scene: Se abre la puerta «API REST» con la petición y el token de Auth0.
- voiceover: Segunda puerta: la API REST. La misma transferencia llega como un POST con un token de acceso de Auth0. El adaptador lo traduce al usuario de monA Bank.
- reads: la puerta «API REST» (0-2s); `POST /api/transfers` (3-6s); `Authorization: Bearer …` → «grace» (6-10s)
- sound: clic al abrirse la puerta

Código (2 líneas): `POST /api/transfers` y `Bearer eyJ…` (el token, abreviado). Al decir «lo traduce», el token se convierte en la etiqueta «usuario local», con `Auth0AccessTokens` debajo en gris. Una segunda copia de la tarjeta recorre el mismo camino.

## Frame 5 — Puerta CLI

- duration: 9s
- scene: Se abre la puerta «Terminal» con la traza del modo demo.
- voiceover: Tercera puerta: la línea de comandos. En modo demo, un adaptador abre unas cuentas de prueba y repite la misma operación.
- reads: la puerta «Terminal» (0-2s); las tres cuentas (3-6s); la línea `[demo] Transferir` (6-9s)
- sound: clic al abrirse la puerta; un tecleo muy bajo

Un terminal pequeño con las líneas de log reales del perfil `demo`, abreviadas sin nombres ni importes: tres `[demo] Abrir cuenta · …` y `[demo] Transferir · … → …` con `· aprobada`. Tercera copia de la tarjeta.

## Frame 6 — Un mismo puerto

- duration: 6s
- scene: Los tres caminos se juntan en un solo enchufe: `TransferCommand` → `MoneyMovementCommands`.
- voiceover: Las tres puertas construyen el mismo comando y llaman al mismo puerto de entrada.
- reads: las tres tarjetas se funden en una (0-3s); `MoneyMovementCommands` (3-6s)
- sound: un solo clic, más grave, al encajar

Es el momento satisfactorio del vídeo: las tres copias de la tarjeta se deslizan hasta superponerse exactamente y se convierten en una, con la etiqueta `TransferCommand`. El enchufe se ilumina en turquesa con `MoneyMovementCommands`.

## Frame 7 — El reloj

- duration: 6s
- scene: Una cuarta puerta, «Programado», con un reloj a las 03:00 y nadie detrás.
- voiceover: Hay una cuarta puerta sin nadie detrás: cada madrugada, el reloj pide la revisión de segmentos.
- reads: la puerta con el reloj (0-3s); `SegmentReviewScheduler` → `SegmentReviewCommands` (3-6s)
- sound: un tic-tac muy corto

La puerta, abajo a la izquierda. El reloj es un círculo fino con las agujas a las 03:00; una flecha gris llega a su propio enchufe, `SegmentReviewCommands`.

## Frame 8 — La seguridad en el borde

- duration: 12s
- scene: Un anillo fino turquesa rodea las puertas: «Auth0 · CSP». El núcleo queda limpio.
- voiceover: Y la seguridad vive en el borde. Auth0 y la política de seguridad de contenidos están en los adaptadores; la aplicación ni siquiera conoce Spring Security, y una regla lo comprueba en cada build.
- reads: el anillo «Auth0 · CSP» (2-6s); la aplicación sin candado (6-9s); el nombre de la regla (9-12s)
- sound: un zumbido muy suave mientras se cierra el anillo

El anillo envuelve solo el lado de las entradas. Al decir «ni siquiera conoce Spring Security», un candado gris intenta entrar en el anillo de aplicación y rebota. Aparece una vez, en mono: `theApplicationDoesNotDependOnSpringSecurity`.

## Frame 9 — El núcleo decide

- duration: 7s
- scene: La transferencia llega al centro: `MoneyTransferService` entre la cuenta de origen y la de destino.
- voiceover: Dentro, decide el dominio. El servicio de transferencias carga las dos cuentas, y cada cuenta protege sus propias reglas.
- reads: la tarjeta entra en el dominio (0-2s); las dos cuentas (2-5s); las reglas, como un borde en cada cuenta (5-7s)
- sound: silencio bajo la voz

Cámara: un acercamiento lento al centro del hexágono, sin cortar. Dos tarjetas de cuenta inclinadas, «Origen» y «Destino», con `CheckingAccount` en gris; entre ellas, `MoneyTransferService`. La transferencia pasa de una a otra y cada cuenta registra su evento: `MoneyWithdrawn` en coral y `MoneyDeposited` en turquesa. Sin importes.

## Frame 10 — La retirada rechazada

- duration: 9s
- scene: Una cuenta: «Retirada» tachada en coral y el saldo quieto.
- voiceover: Si una retirada deja la cuenta por debajo de lo permitido, el dominio la rechaza y el saldo no se mueve.
- reads: la cuenta y su saldo (0-3s); la retirada (3-6s); el tachado y el saldo quieto (6-9s)
- sound: un golpe seco y bajo en el tachado

Entra una tarjeta de cuenta con su saldo dibujado como una barra, sin cifras. La retirada se tacha con el mismo estilo que los movimientos rechazados de la web; aparece `WithdrawalRejected` en gris y la barra del saldo no se mueve. Después la cámara vuelve a abrirse al hexágono entero.

## Frame 11 — El repositorio intercambiable

- duration: 13.5s
- scene: El enchufe `CheckingAccountRepository` y tres clavijas que se turnan: PostgreSQL en Neon, H2 y en memoria.
- voiceover: Para guardar, el dominio solo conoce un puerto. En producción lo implementa JPA sobre PostgreSQL, en Neon; en local, H2; y en los tests, un doble en memoria. El núcleo no nota la diferencia.
- reads: el enchufe de salida (0-3s); «PostgreSQL · Neon» (3-7s); «H2» (7-9s); «En memoria» (9-11s); el núcleo, igual (11-13.5s)
- sound: un clic metálico en cada cambio de clavija

A la derecha. Cada clavija es un paralelogramo que entra, encaja y sale. Debajo, en gris: `JpaCheckingAccountRepository` (con «JPA + Flyway») y `InMemoryCheckingAccountRepository`. El dominio no se mueve ni un píxel durante los cambios: esa quietud es el mensaje.

## Frame 12 — El outbox

- duration: 9s
- scene: El enchufe `DomainEventPublisher` → tabla outbox → relay.
- voiceover: Los eventos del dominio salen por otro puerto a una tabla outbox, en la misma transacción, y un relay los entrega después.
- reads: el evento sale del dominio (0-3s); entra en la tabla outbox junto a la cuenta (3-6s); el relay lo entrega (6-9s)
- sound: un roce de papel al entrar en la tabla

Los eventos son fichas pequeñas con nombres reales (`MoneyWithdrawn`, `MoneyDeposited`). La cuenta y la ficha entran a la vez en la base de datos («misma transacción»); después la ficha sale por el relay con un breve retraso.

## Frame 13 — La agencia tributaria

- duration: 7s
- scene: El enchufe `IncomeVerifier` → «Agencia tributaria (simulada)». Con la segunda frase (#250, 04-12-2026), la cuarta salida: el enchufe `SecurityAlerts` → «Avisos · Telegram» (`TelegramSecurityAlerts`).
- voiceover: Para saber si un cliente tiene ingresos altos, el dominio pregunta a una agencia tributaria simulada. Y si un ataque se repite, la aplicación avisa por otro puerto, y Telegram lo entrega.
- reads: el enchufe (0-3s); la agencia simulada (3-7s)
- sound: silencio bajo la voz

Tercera salida, abajo a la derecha. Etiqueta «simulada» en gris y `FakeTaxAgencyIncomeVerifier` debajo.

## Frame 14 — La prueba

- duration: 13s
- scene: Los cambios del proyecto entran por el borde (acceso con Auth0, alta con Auth0, tokens en la API, CSP) y el contador marca «Archivos del núcleo cambiados: 0».
- voiceover: Otro ejemplo de la abstracción de la arquitectura es la seguridad. Hemos añadido el inicio de sesión con Auth0, el alta, los tokens de la API y la política de seguridad sin cambiar un solo archivo del dominio ni de la aplicación.
- reads: las cuatro fichas de cambios se posan bajo el hexágono, del lado del borde (2-8s); el contador a 0 (8-13s)
- sound: un clic por ficha; silencio en el cero

El momento grande del vídeo, a unos dos tercios. Las fichas nombran los cambios, nunca los números de PR (decisión del usuario del 28-11-2026); se alinean bajo el hexágono y sus líneas llegan solo al anillo de adaptadores. El contador, en Tektur grande (unos 150 px), se queda clavado en 0 en el centro del hexágono.

## Frame 15 — ArchUnit

- duration: 8s
- scene: Las flechas del hexágono apuntan hacia dentro; «Reglas de ArchUnit» (sin número desde #250: no se queda viejo con la próxima regla).
- voiceover: Y para que siga así, las reglas de ArchUnit comprueban en cada build que todas las dependencias apuntan hacia el hexágono.
- reads: las flechas hacia dentro (0-4s); «Reglas de ArchUnit» (4-8s)
- sound: un pulso suave cuando todas las flechas apuntan al centro

Flechas finas desde cada adaptador hacia el centro, dibujándose a la vez. Una flecha que intenta salir del dominio hacia fuera se pone en coral y desaparece.

## Frame 16 — Cierre

- duration: 8s
- scene: La idea en dos líneas mientras la música rompe; después, fundido al fondo y el logo de monA Bank que se desvanece.
- voiceover: Fuera pueden cambiar las tecnologías, pero dentro el núcleo sigue igual.
- reads: la idea, palabra a palabra con la voz (0-4s); fundido al fondo (5-7s); el logo de monA Bank, que se desvanece con la música hasta el final (7-15s)
- sound: el golpe de la música entra con la frase (tras el silencio del tema); después la música sola hasta desvanecerse

Sin eslogan, sin stack ni enlace (usuario, 28 y 30-11-2026). La idea aparece en Tektur sobre el hexágono entero mientras la música rompe. Al acabar la frase, todo se funde al fondo y aparece el logo de monA Bank en el centro, que se desvanece con la música. El cierre dura 11 s más que la frase (`sync-timing.mjs --hold 11`).
