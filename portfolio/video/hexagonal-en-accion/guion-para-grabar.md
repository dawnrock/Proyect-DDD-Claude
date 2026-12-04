# Guion para grabar · Arquitectura hexagonal en acción

Solo lo que hay que decir, en 16 bloques. Entre bloque y bloque, **calla unos 2 segundos**: así se corta la grabación sin tener que transcribirla. Si un bloque sale mal, calla, y repite el bloque entero desde el principio; al terminar, dime qué bloques repetiste.

Duración de referencia con la voz de borrador: unos 2:16. No hace falta igualarla: lee a tu ritmo natural, tranquilo.

Pronunciación de los términos técnicos: como los digas normalmente en el trabajo (por ejemplo, «Auth0» como «auth zero», «htmx» letra a letra, «ArchUnit», «outbox» y «relay» en inglés). Lo importante es decirlos siempre igual.

## 1 · Gancho

Una transferencia puede llegar desde la web, desde la API o desde una tarea automática. Por dentro, monA Bank hace exactamente lo mismo. Veamos por qué.

## 2 · El hexágono

monA Bank sigue la arquitectura hexagonal. En el centro, el dominio: las cuentas corrientes y sus reglas. Alrededor, la aplicación, con sus puertos: contratos que dicen qué se le puede pedir al sistema y qué necesita para responder. Y fuera, los adaptadores: la tecnología.

## 3 · Puerta web

Primera puerta: la web. El cliente inicia sesión en Auth0, no en monA Bank, rellena la transferencia y htmx actualiza el saldo sin recargar la página.

## 4 · Puerta API REST

Segunda puerta: la API REST. La misma transferencia llega como un POST con un token de acceso de Auth0. El adaptador lo traduce al usuario de monA Bank.

## 5 · Puerta CLI

Tercera puerta: la línea de comandos. En modo demo, un adaptador abre unas cuentas de prueba y repite la misma operación.

## 6 · Un mismo puerto

Las tres puertas construyen el mismo comando y llaman al mismo puerto de entrada.

## 7 · El reloj

Hay una cuarta puerta sin nadie detrás: cada madrugada, el reloj pide la revisión de segmentos.

## 8 · La seguridad en el borde

Y la seguridad vive en el borde. Auth0 y la política de seguridad de contenidos están en los adaptadores; la aplicación ni siquiera conoce Spring Security, y una regla lo comprueba en cada build.

## 9 · El núcleo decide

Dentro, decide el dominio. El servicio de transferencias carga las dos cuentas, y cada cuenta protege sus propias reglas.

## 10 · La retirada rechazada

Si una retirada deja la cuenta por debajo de lo permitido, el dominio la rechaza y el saldo no se mueve.

## 11 · El repositorio intercambiable

Para guardar, el dominio solo conoce un puerto. En producción lo implementa JPA sobre PostgreSQL, en Neon; en local, H2; y en los tests, un doble en memoria. El núcleo no nota la diferencia.

## 12 · El outbox

Los eventos del dominio salen por otro puerto a una tabla outbox, en la misma transacción, y un relay los entrega después.

## 13 · La agencia tributaria

Para saber si un cliente tiene ingresos altos, el dominio pregunta a una agencia tributaria simulada. Y si un ataque se repite, la aplicación avisa por otro puerto, y Telegram lo entrega.

## 14 · La prueba

Otro ejemplo de la abstracción de la arquitectura es la seguridad. Hemos añadido el inicio de sesión con Auth0, el alta, los tokens de la API y la política de seguridad sin cambiar un solo archivo del dominio ni de la aplicación.

## 15 · ArchUnit

Y para que siga así, las reglas de ArchUnit comprueban en cada build que todas las dependencias apuntan hacia el hexágono.

## 16 · Cierre

Fuera pueden cambiar las tecnologías, pero dentro el núcleo sigue igual.
