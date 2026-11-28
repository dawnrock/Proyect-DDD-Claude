# Líneas argumentales · Arquitectura hexagonal en acción

Tres vídeos distintos para la #190, solo en palabras, como pide la guía de HyperFrames (`story.md`).

**Decisión (usuario, 28-11-2026):** la **A** es el vídeo 1 (`script.md`). La **B** pasa al vídeo 2 ([#191](https://github.com/dawnrock/Proyect-DDD-Claude/issues/191)) como su segunda mitad, después del paso de capas a hexagonal, para que cada vídeo tenga una sola idea. La C no se usa.

Las tres cuentan el modo realista (solo Auth0) y usan solo datos del repositorio.

**La idea que hay que recordar:** cambia la tecnología del borde; el núcleo sigue igual.

**Datos que puede usar cualquier línea** (comprobados el 28-11-2026):

- El perfil `demo` abre unas cuentas de prueba y repite una transferencia; una retirada que deja la cuenta por debajo de lo permitido se rechaza (`DomainModelRunner`, `WithdrawalRejected`). El vídeo no enseña sus nombres ni sus importes (usuario, 28-11-2026).
- La web (`TransferWebController`), la API (`TransferController`, `POST /api/transfers` con un token de acceso de Auth0) y la línea de comandos crean el mismo `TransferCommand` y llaman al mismo puerto de entrada, `MoneyMovementCommands.transfer`.
- El inicio de sesión con Auth0, el alta, los tokens de la API y la CSP se añadieron sin cambiar **ningún** archivo de `domain` ni de `application` (comprobado con el `git diff` de cada merge). El vídeo nombra los cambios, no las PR (usuario, 28-11-2026).
- 21 reglas de ArchUnit en `HexagonalArchitectureTests`, además de `DomainIsolationTests`.

---

## A · Una transferencia, tres puertas (elegida para el vídeo 1)

*Sigue un ejemplo real de principio a fin, con personas a las que el espectador puede poner nombre, y termina con un dato que el repositorio demuestra.*

- **Planteamiento y forma:** un ejemplo concreto que recorre todo el vídeo, en un único encuadre que se va recomponiendo. El hexágono no sale nunca de la pantalla: a su alrededor se abren las puertas, la transferencia entra, el núcleo decide y las salidas se iluminan.
- **Qué ve y qué siente el espectador:** la misma transferencia llega tres veces, por tres puertas distintas, y cada vez pasa lo mismo por dentro. Es tranquilo y claro, y resulta satisfactorio ver los tres caminos juntarse en uno.
- **Los dos primeros segundos:** sobre el fondo oscuro entra la tarjeta «Transferencia», inclinada como los botones de la web. Detrás se dibuja el contorno vacío de un hexágono.
- **Momentos:**
  1. Una transferencia.
  2. El hexágono: dominio, aplicación y adaptadores.
  3. Tres puertas que se juntan en `MoneyMovementCommands`: la web con Auth0, la API REST con un token de Auth0 y la línea de comandos.
  4. El reloj como cuarta puerta.
  5. La seguridad en el borde.
  6. El núcleo decide: una retirada se rechaza.
  7. Salidas intercambiables: Neon, H2 o memoria; el outbox; la agencia tributaria.
  8. La prueba: los cambios del borde y cero archivos del núcleo.
  9. ArchUnit hace que siga así.
  10. La idea final y el logo.
- **Estética:**
  - El fondo de monA Bank, `#212529`.
  - Títulos en Tektur, etiquetas en Sora y código en JetBrains Mono.
  - El hexágono, con líneas finas `#5b636b`; los adaptadores, como paralelogramos inclinados.
  - Turquesa para el dinero que entra y el camino que sale bien; coral para el dinero que sale y el rechazo.
- **Sonido:** lo lleva la voz del usuario. Debajo, un pulso constante muy bajo (opcional) y un clic suave cada vez que se abre una puerta.
- **Duración:** unos 2:15–2:45.

## B · Cambia el borde, no el centro (pasa al vídeo 2, #191)

*La más atrevida: un antes y un después contado con la propia historia del proyecto.*

- **Planteamiento y forma:** la vida antes y después, con cortes que mantienen una forma mientras todo cambia. El hexágono se queda quieto en el centro mientras se sustituye todo lo que lo rodea.
- **Qué ve y qué siente el espectador:** la misma app en distintos momentos. Primero, la versión inicial con formulario de acceso y H2. Después, Auth0, PostgreSQL en Neon y una CSP. Con cada cambio, el borde se da la vuelta como una carta y el centro ni parpadea. Transmite estabilidad.
- **Los dos primeros segundos:** la pantalla partida en «antes» y «ahora»: a la izquierda el formulario de acceso, a la derecha «Entrar con Auth0», y los dos apuntando al mismo hexágono.
- **Momentos:**
  1. Antes y ahora.
  2. El hexágono.
  3. Cambio 1: del formulario de acceso a Auth0.
  4. Cambio 2: de H2 a PostgreSQL, con el doble en memoria de los tests.
  5. Cambio 3: de no tener CSP a tenerla.
  6. El contador «archivos del dominio cambiados: 0».
  7. ArchUnit.
  8. La idea final y el logo.
- **Estética:** como la A, con un giro lento de los paralelogramos inclinados en cada cambio y el contador del cero grande, en Tektur.
- **Sonido:** la voz y un giro suave en cada cambio.
- **Duración:** unos 1:45–2:15.
- **Riesgo:** enseña menos cómo viaja una petición y se apoya en la historia del proyecto, que el espectador no ve en la app.

## C · Dentro de una petición (descartada)

- **Planteamiento y forma:** el propio objeto es la explicación, con un zoom sin fin. La cámara se sumerge desde el navegador en la petición, de ahí al núcleo y después sale a la base de datos.
- **Qué ve y qué siente el espectador:** una petición HTTP a `POST /api/transfers`, seguida como si fuera un paquete. En la puerta se comprueba el token de Auth0; la petición se convierte en un `TransferCommand`; el comando entra por el puerto; el agregado decide; el outbox escribe un evento. Cada zoom aterriza en la capa siguiente.
- **Los dos primeros segundos:** la pantalla de un móvil con el botón «Transferir» pulsado; la cámara se sumerge en el botón.
- **Momentos:**
  1. La pulsación.
  2. El token en la puerta.
  3. El comando.
  4. El puerto.
  5. `CheckingAccount` decide.
  6. El repositorio y el outbox.
  7. Zoom hacia atrás hasta el hexágono entero, con las demás puertas.
  8. La idea final y el logo.
- **Estética:** como la A, con profundidad: cada capa es un plano más oscuro.
- **Sonido:** la voz y un silbido suave en cada inmersión.
- **Duración:** unos 2:00–2:30.
- **Riesgo:** solo hay un camino; las otras puertas (web, línea de comandos, el reloj) aparecen únicamente al final.
