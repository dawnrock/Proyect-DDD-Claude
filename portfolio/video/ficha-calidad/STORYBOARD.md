# Storyboard · Ficha de calidad de monA Bank

Documento de trabajo (en español). Vídeo 5 de la serie de portfolio (#194, parte de #189). Formato `STORYBOARD.md` de HyperFrames: la narración de cada fotograma (`- voiceover:`) la dice la voz del avatar de HeyGen del usuario y de ella salen los subtítulos.

## Reglas de composición

- **Las cifras solo en pantalla:** la voz no dice ningún número, así no se queda vieja; cada cifra sale de `data.json`, que rellena `collect.mjs` desde el repositorio, y cuenta hacia arriba al aparecer.
- **OWASP:** se dice que las categorías del Top 10 están analizadas en el modelo de amenazas, nunca que el proyecto «cumple» el Top 10 (regla de #194).
- **Marca monA Bank** como en los vídeos 1 y 2: Tektur para las cifras, Sora para las etiquetas, JetBrains Mono para las clases y archivos; logo pequeño arriba a la izquierda; nada encima de la franja de subtítulos.
- **Sonido:** «Epic Hip Hop» de principio a fin, con el golpe justo al acabar la frase final.

## Frame 1 — Gancho

- duration: 4s
- scene: «monA Bank en cifras» y, debajo, «sacadas del propio repositorio».
- voiceover: monA Bank en cifras, sacadas del propio repositorio.

## Frame 2 — Tests y arquitectura

- duration: 6s
- scene: Dos cifras grandes que cuentan hacia arriba: tests y reglas de ArchUnit; debajo, «en cada build».
- voiceover: En cada build pasan todos los tests y las reglas de ArchUnit que vigilan la arquitectura.

## Frame 3 — Análisis estático

- duration: 6s
- scene: Cuatro fichas: Checkstyle, PMD, SpotBugs y Find Security Bugs; debajo, «línea base de PMD: 0 avisos».
- voiceover: El análisis estático, con Find Security Bugs, rompe el build ante cualquier aviso nuevo.

## Frame 4 — OWASP

- duration: 7s
- scene: Las diez categorías del OWASP Top 10 en dos columnas; las analizadas se encienden en turquesa y la que no aplica queda en gris con «no aplica»; arriba, «Modelo de amenazas · ADR 0030».
- voiceover: La seguridad se analiza con el OWASP Top 10 en un modelo de amenazas que se revisa en cada cambio de seguridad.

## Frame 5 — Contrato e idiomas

- duration: 6s
- scene: «API · contrato» con su versión y «Schemathesis»; al lado, los idiomas de la web como fichas.
- voiceover: El contrato de la API está versionado y probado, y la web habla el idioma de quien la usa.

## Frame 6 — Decisiones y proceso

- duration: 6s
- scene: Tres cifras: ADR, issues cerradas y PRs fusionadas; debajo, el stack (Java, Spring Boot).
- voiceover: Y cada decisión queda escrita, issue a issue.

## Frame 7 — Cierre

- duration: 4s
- scene: La idea final; después, fundido al fondo y el logo de monA Bank que se desvanece, como en los vídeos 1 y 2.
- voiceover: Calidad que se mide, no que se promete.
