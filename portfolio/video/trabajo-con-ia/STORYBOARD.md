# Storyboard · Cómo trabajo con IA en monA Bank

Documento de trabajo (en español). Vídeo 4 de la serie de portfolio (#193, parte de #189). Formato `STORYBOARD.md` de HyperFrames: la narración de cada fotograma (`- voiceover:`) la dice la voz del avatar de HeyGen del usuario y de ella salen los subtítulos.

## Reglas de composición

- **Todo comprobable en el repositorio:** cada pieza que se nombra existe en `.claude/` (skills, agentes, hooks), `.github/workflows/` o `docs/`; el ejemplo es la serie de Auth0 (#196 → PR #200, #198 → PR #202, contratos en `docs/contracts/`). Sin cifras en la voz, para que no se quede vieja.
- **Sin secretos ni datos personales en pantalla:** ni tokens, ni correos, ni nombres de usuario; las tarjetas de issue y PR solo llevan número y título.
- **Hilo conductor:** arriba, el carril del ciclo (Issue → Plan → TDD → PR → CI → Merge → Render), que se enciende paso a paso.
- **Marca monA Bank** como en los vídeos 1, 2 y 5: Tektur para títulos, Sora para etiquetas, JetBrains Mono para comandos y archivos; logo pequeño arriba a la izquierda; nada encima de la franja de subtítulos.
- **Sonido:** «Epic Hip Hop» de principio a fin, con el golpe justo al acabar la frase final.

## Frame 1 — Gancho

- duration: 5s
- scene: «De la issue a producción, con IA»; el carril del ciclo aparece de izquierda a derecha.
- voiceover: Así trabajo con Claude Code en monA Bank, de la issue a producción.

## Frame 2 — Issue y plan

- duration: 8s
- scene: Una tarjeta de issue («#196 · Inicio de sesión web con Auth0»); `/plan-feature` la convierte en un plan (`docs/plans/…md`) con tareas y casillas, que vuelve a la issue como comentario. Se encienden «Issue» y «Plan».
- voiceover: Cada tarea empieza como una issue de GitHub. Claude la analiza y escribe un plan, que se publica en la propia issue antes de tocar el código.

## Frame 3 — TDD

- duration: 7s
- scene: `/implement-plan`; un test en rojo pasa a verde, después el código, y una pila de commits, uno por tarea; debajo, `./mvnw verify`. Se enciende «TDD».
- voiceover: Después lo implementa con TDD: primero un test que falla, luego el código, y un commit por tarea.

## Frame 4 — Skills y agentes

- duration: 8s
- scene: Dos columnas de fichas: las skills (`plan-feature`, `implement-plan`, `implement-plan-team`, `advance-issues`, `ddd-building-block`, `hexagonal-adapter`, `security-audit`) y los agentes (`revisor-ddd`, `buscador-referencias`, `backend-dev`, `web-dev`).
- voiceover: Las skills guardan el método de trabajo, y los agentes se reparten el resto: uno revisa el diseño, otro busca referencias.

## Frame 5 — Back y web en equipo

- duration: 9s
- scene: En el centro, el contrato (`docs/contracts/auth0-web-login.md`) que se congela con un candado; a la izquierda `backend-dev`, a la derecha `web-dev`, cada uno con su rama; las dos convergen en una sola PR («PR #200»). Se enciende «PR».
- voiceover: Cuando una issue toca back y web, dos agentes acuerdan un contrato, lo congelan y cada uno implementa su lado en paralelo. Así se hizo el inicio de sesión con Auth0.

## Frame 6 — Hooks

- duration: 6s
- scene: Tres fichas de hook con su momento: «antes de leer · block-backlog-json», «tras un comando · clean-merged-worktrees», «al esperar o acabar · notify-telegram».
- voiceover: Los hooks automatizan lo de siempre: limpian lo que ya se fusionó y me avisan por Telegram.

## Frame 7 — Integración continua

- duration: 8s
- scene: La lista de checks del CI que se van poniendo en verde: JUnit y ArchUnit, análisis estático, contrato OpenAPI y Schemathesis, dependencias vulnerables, acciones fijadas por SHA, estado del proyecto, revisión de Claude. Se enciende «CI».
- voiceover: Ninguna PR entra sin pasar la integración continua: tests, arquitectura, análisis estático, el contrato de la API y las dependencias.

## Frame 8 — Seguridad en el ciclo

- duration: 8s
- scene: «Modelo de amenazas · ADR 0030» con el OWASP Top 10 de fondo; una acción de GitHub con su SHA en lugar de la etiqueta; un aviso de seguridad que sale hacia Telegram.
- voiceover: La seguridad va dentro del ciclo: cada cambio de seguridad revisa el modelo de amenazas, y las acciones del CI van fijadas por su hash.

## Frame 9 — Merge, Render y memoria

- duration: 8s
- scene: La PR se fusiona con todo en verde y la flecha llega a «Render»; después, `docs/ia/estado-del-proyecto.md` se escribe solo: «siguiente paso». Se encienden «Merge» y «Render».
- voiceover: Con todo en verde, se fusiona y se despliega en Render. Y el estado del proyecto queda escrito para la siguiente sesión.

## Frame 10 — Cierre

- duration: 5s
- scene: La idea final palabra a palabra; después, fundido al fondo y el logo de monA Bank que se desvanece, como en los vídeos 1, 2 y 5.
- voiceover: La IA escribe el código; las reglas deciden qué llega a producción.
