# Storyboard · Demo de producto de monA Bank

Documento de trabajo (en español). Vídeo 3 de la serie de portfolio (#192, parte de #189). Formato `STORYBOARD.md` de HyperFrames: la narración de cada fotograma (`- voiceover:`) la dice la voz del avatar de HeyGen del usuario y de ella salen los subtítulos.

## Reglas de composición

- **La app de verdad:** cada fotograma es un clip que graba `capture.mjs` con Playwright (`clips/NN-*.mp4`, fuera de git). Grabación mixta (decisión del usuario del 04-12-2026): los fotogramas 1-3 en Render, sin iniciar sesión; los 4-8 en local con el perfil demo, el mismo código, con datos ficticios (Ada Lovelace, `example.com`). Una etiqueta encima de la ventana dice dónde se grabó cada tramo.
- **La ventana:** el clip va dentro de un marco al 78 %, centrado, para que no lo tapen los subtítulos ni la etiqueta.
- **Sin cifras en la voz** y sin datos personales en pantalla.
- **«Confirma tu correo» (#233):** solo se llega a esa página tras entrar en Auth0 con un correo sin confirmar, así que la regla se dice sobre la pantalla de Auth0.
- **Sonido:** «Epic Hip Hop» de principio a fin, con el golpe justo al acabar la frase final.

## Frame 1 — Intro

- duration: 5s
- scene: Clip `01-intro`: la intro animada del logo y la bienvenida con sus dos puertas. Etiqueta: «En producción · Render».
- voiceover: Esto es monA Bank, en producción en Render.

## Frame 2 — Idiomas

- duration: 7s
- scene: Clip `02-languages`: el selector de idioma recorre inglés, catalán, euskera y vuelve al español; las puertas cambian de idioma.
- voiceover: La web habla el idioma de quien la usa: español, inglés, catalán y euskera.

## Frame 3 — Auth0

- duration: 8s
- scene: Clip `03-auth0`: «Quiero ser cliente» lleva a la pantalla de Auth0 (no se escribe nada en ella).
- voiceover: Para hacerse cliente o entrar, la identidad la pone Auth0, y el alta solo sigue con el correo confirmado.

## Frame 4 — La cuenta

- duration: 7s
- scene: Clip `04-account`: el inicio de sesión de ada y el detalle de su cuenta (titular y segmento, IBAN, saldo, movimientos). Etiqueta: «En local · perfil demo · el mismo código».
- voiceover: Dentro, cada cliente ve su cuenta: el IBAN, el saldo y su segmento.

## Frame 5 — Ingreso y retirada

- duration: 7s
- scene: Clip `05-deposit-withdrawal`: un ingreso aprobado y una retirada aprobada, con los iconos de la marca y el aviso de cada operación.
- voiceover: Puede ingresar y retirar dinero, y cada movimiento queda en su historial.

## Frame 6 — Retirada rechazada

- duration: 7s
- scene: Clip `06-rejected`: una retirada que deja el saldo por debajo de lo permitido; el aviso del rechazo y el movimiento «Rechazado».
- voiceover: Si una retirada rompe una regla del negocio, el dominio la rechaza y explica por qué.

## Frame 7 — Transferencia

- duration: 7s
- scene: Clip `07-transfer`: una transferencia a la cuenta de grace, con el IBAN de destino; el aviso y el movimiento.
- voiceover: Las transferencias mueven el dinero entre dos cuentas en una sola operación.

## Frame 8 — Otra cuenta e idiomas

- duration: 9s
- scene: Clip `08-another-languages`: «Abrir otra cuenta» con su depósito inicial; después la cuenta nueva en inglés, catalán y euskera, con los importes y las fechas en el formato de cada idioma.
- voiceover: Puede abrir otra cuenta, y los importes y las fechas siguen el formato de cada idioma.

## Frame 9 — Cierre

- duration: 5s
- scene: La idea final palabra a palabra; debajo, «Java 21 · Spring Boot 4.2 · DDD · Hexagonal · Auth0» y las direcciones de la app y del repositorio; después, fundido al fondo y el logo de monA Bank que se desvanece, como en el resto de la serie.
- voiceover: monA Bank: hecho con DDD, arquitectura hexagonal y Auth0.
