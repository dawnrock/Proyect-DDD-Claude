# Guion · Del monolito en capas a la arquitectura hexagonal

Documento de trabajo (en español). La narración, frase a frase, tal como la dice la voz del avatar de HeyGen; el storyboard (`STORYBOARD.md`) es la fuente y este guion se genera de él. Cada afirmación está comprobada en el repositorio (tabla del plan, `docs/plans/2026-12-02-monolith-to-hexagonal-video.md`).

## 1 · Gancho

monA Bank empezó como un monolito en capas y hoy es una arquitectura hexagonal. Esta es la historia del cambio.

## 2 · Las capas

En la primera fase había cuatro capas: presentación, aplicación, dominio y persistencia. Cada una solo llama a la de abajo, y ArchUnit lo comprueba en cada build.

## 3 · La transferencia en capas

Una transferencia entraba por el controlador, que llamaba a un servicio concreto, y el servicio, a un repositorio concreto.

## 4 · El acoplamiento

Todo dependía de clases concretas: cambiar la base de datos o añadir otra entrada obligaba a tocar el servicio.

## 5 · La inversión

Así que se invirtieron las dependencias. La aplicación declara puertos: interfaces de lo que ofrece y de lo que necesita. Y la tecnología se enchufa desde fuera.

## 6 · La transferencia en el hexágono

La misma transferencia entra ahora por un adaptador, llega a un puerto de entrada y sale a la base de datos por un puerto de salida.

## 7 · Lo que no cambió

Y el servicio de transferencias del dominio pasó de una fase a la otra sin cambiar ni una línea.

## 8 · Las reglas nuevas

ArchUnit también cambió de reglas: ahora comprueba que todas las dependencias apuntan hacia el hexágono.

## 9 · Cambia el borde

Con el hexágono en su sitio, el proyecto siguió creciendo. Y todo cambió por fuera.

## 10 · Primer cambio: el acceso

Primer cambio: el acceso. Del formulario con usuario y contraseña a Auth0, con OpenID Connect.

## 11 · Segundo cambio: la persistencia

Segundo: la persistencia. De repositorios en memoria a PostgreSQL en Neon, con H2 en local y un doble en memoria en los tests.

## 12 · Tercer cambio: la seguridad del navegador

Tercero: la seguridad del navegador. De no tener política a una Content Security Policy obligatoria.

## 13 · El contador

Tres cambios grandes, y en el dominio y la aplicación, cero archivos cambiados.

## 14 · Un puerto nuevo

Y cuando hizo falta algo nuevo, avisar de ataques repetidos, bastó un puerto nuevo: la aplicación lo declara y Telegram se enchufa desde fuera.

## 15 · Las dos versiones

Las dos versiones siguen desplegadas en Render: el monolito y el hexágono, una al lado de la otra.

## 16 · Cierre

Cambia el borde, no el centro.
