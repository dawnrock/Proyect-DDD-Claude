# Storyboard · Del monolito en capas a la arquitectura hexagonal

Documento de trabajo (en español, como los del vídeo 1). Vídeo 2 de la serie de portfolio (#191, parte de #189). Sigue el formato `STORYBOARD.md` de HyperFrames: cada fotograma clave es una frase de la narración (`- voiceover:`), que la voz del avatar de HeyGen del usuario dice tal cual (`heygen-voice.mjs`) y de la que salen los subtítulos.

## Reglas de composición (valen para todo el vídeo)

- **Marca monA Bank**, como el vídeo 1: fondo `--mona-ground`, turquesa `--mona-rise` para lo que entra en juego, gris para lo que ya estaba, coral `--mona-drop` para lo que se rompe; Tektur en los títulos, Sora en las etiquetas, JetBrains Mono en las clases; logo pequeño arriba a la izquierda todo el vídeo.
- **Dos partes y un solo escenario:** en la primera, cuatro capas apiladas en el centro; en «La inversión», las capas se pliegan en el hexágono del vídeo 1 (mismas medidas). En la segunda, el hexágono no se mueve ni parpadea: solo cambian las tarjetas del borde, que giran como cartas.
- **Datos:** todo sale de la etiqueta `v1-monolito`, de `v2-hexagonal` o del historial (tabla del plan). Sin datos de prueba ni números de PR.
- **Texto:** como mínimo 34 px (textura de código) y 40 px (etiquetas); nada encima de la franja de subtítulos.
- **Sonido:** la voz manda; «Epic Hip Hop» de principio a fin, baja bajo la voz, con el golpe al acabar la frase final.

## Frame 1 — Gancho

- duration: 9s
- scene: Dos fotos del mismo proyecto: a la izquierda las capas apiladas (`v1-monolito`), a la derecha el hexágono (`v2-hexagonal`); una flecha entre ellas.
- voiceover: monA Bank empezó como un monolito en capas y hoy es una arquitectura hexagonal. Esta es la historia del cambio.

## Frame 2 — Las capas

- duration: 12s
- scene: Las dos fotos se apartan y en el centro se apilan cuatro bandas: Presentación, Aplicación, Dominio, Persistencia, con flechas hacia abajo y el nombre de la regla de ArchUnit debajo.
- voiceover: En la primera fase había cuatro capas: presentación, aplicación, dominio y persistencia. Cada una solo llama a la de abajo, y ArchUnit lo comprueba en cada build.

## Frame 3 — La transferencia en capas

- duration: 10s
- scene: La tarjeta «Transferencia» baja por las capas iluminando `TransferController`, `CheckingAccountService` e `InMemoryCheckingAccountRepository`.
- voiceover: Una transferencia entraba por el controlador, que llamaba a un servicio concreto, y el servicio, a un repositorio concreto.

## Frame 4 — El acoplamiento

- duration: 10s
- scene: Las flechas entre clases concretas se ponen en coral; un candado sobre el servicio.
- voiceover: Todo dependía de clases concretas: cambiar la base de datos o añadir otra entrada obligaba a tocar el servicio.

## Frame 5 — La inversión

- duration: 12s
- scene: Las capas se pliegan en el hexágono: el dominio al centro, la aplicación alrededor con sus enchufes, los adaptadores fuera. Las flechas giran hasta apuntar hacia dentro.
- voiceover: Así que se invirtieron las dependencias. La aplicación declara puertos: interfaces de lo que ofrece y de lo que necesita. Y la tecnología se enchufa desde fuera.

## Frame 6 — La transferencia en el hexágono

- duration: 10s
- scene: La tarjeta entra por un adaptador a la izquierda, llega al enchufe de entrada `CheckingAccountCommands` y sale por el de la base de datos, `CheckingAccountRepository`.
- voiceover: La misma transferencia entra ahora por un adaptador, llega a un puerto de entrada y sale a la base de datos por un puerto de salida.

## Frame 7 — Lo que no cambió

- duration: 8s
- scene: Zoom al centro: `MoneyTransferService` con un sello «sin cambios» y las dos etiquetas, `v1-monolito` y `v2-hexagonal`.
- voiceover: Y el servicio de transferencias del dominio pasó de una fase a la otra sin cambiar ni una línea.

## Frame 8 — Las reglas nuevas

- duration: 9s
- scene: Flechas desde los adaptadores hacia el centro con el nombre `HexagonalArchitectureTests`; una flecha que intenta salir del dominio se pone en coral y desaparece.
- voiceover: ArchUnit también cambió de reglas: ahora comprueba que todas las dependencias apuntan hacia el hexágono.

## Frame 9 — Cambia el borde

- duration: 8s
- scene: Rótulo «Cambia el borde, no el centro»; el hexágono queda quieto y aparecen las tarjetas del borde, de espaldas.
- voiceover: Con el hexágono en su sitio, el proyecto siguió creciendo. Y todo cambió por fuera.

## Frame 10 — Primer cambio: el acceso

- duration: 9s
- scene: La tarjeta «Formulario» gira y muestra «Auth0 · OpenID Connect»; el centro ni parpadea.
- voiceover: Primer cambio: el acceso. Del formulario con usuario y contraseña a Auth0, con OpenID Connect.

## Frame 11 — Segundo cambio: la persistencia

- duration: 11s
- scene: La tarjeta «En memoria» gira y muestra «PostgreSQL · Neon»; debajo, «H2 · local» y «En memoria · tests».
- voiceover: Segundo: la persistencia. De repositorios en memoria a PostgreSQL en Neon, con H2 en local y un doble en memoria en los tests.

## Frame 12 — Tercer cambio: la seguridad del navegador

- duration: 9s
- scene: La tarjeta «Sin política» gira y muestra «Content Security Policy»; un marco turquesa rodea las entradas.
- voiceover: Tercero: la seguridad del navegador. De no tener política a una Content Security Policy obligatoria.

## Frame 13 — El contador

- duration: 8s
- scene: Sobre el centro, «Archivos del dominio y de la aplicación cambiados» y un contador que se queda en 0.
- voiceover: Tres cambios grandes, y en el dominio y la aplicación, cero archivos cambiados.

## Frame 14 — Un puerto nuevo

- duration: 11s
- scene: En el borde derecho aparece una tarjeta nueva, «Telegram», que se enchufa a un enchufe nuevo de la aplicación, `SecurityAlerts`; el dominio sigue quieto.
- voiceover: Y cuando hizo falta algo nuevo, avisar de ataques repetidos, bastó un puerto nuevo: la aplicación lo declara y Telegram se enchufa desde fuera.

## Frame 15 — Las dos versiones

- duration: 9s
- scene: Las dos fotos del gancho vuelven, cada una con la etiqueta «Render», una al lado de la otra.
- voiceover: Las dos versiones siguen desplegadas en Render: el monolito y el hexágono, una al lado de la otra.

## Frame 16 — Cierre

- duration: 5s
- scene: La idea final en dos líneas sobre el hexágono quieto; después, fundido al fondo y el logo de monA Bank que se desvanece, como en el vídeo 1.
- voiceover: Cambia el borde, no el centro.
