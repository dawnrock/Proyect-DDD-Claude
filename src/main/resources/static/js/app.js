// Comportamiento del frontend web (ADR 0016). Todo es mejora progresiva: sin JavaScript la web funciona igual.
(() => {
    'use strict';

    const reducedMotion = window.matchMedia('(prefers-reduced-motion: reduce)').matches;

    // Transiciones entre páginas (@view-transition en app.css). Chromium cancela algunas, por ejemplo tras enviar un
    // formulario, y rechaza sus promesas: la página se muestra igual, así que el rechazo no debe llegar a la consola.
    const ignoreAbortedTransition = (event) => {
        const transition = event.viewTransition;
        if (transition) {
            [transition.ready, transition.finished, transition.updateCallbackDone]
                .forEach((promise) => promise?.catch(() => {}));
        }
    };
    window.addEventListener('pageswap', ignoreAbortedTransition);
    window.addEventListener('pagereveal', ignoreAbortedTransition);

    // Entrada de la página con Motion: los bloques de <main> aparecen escalonados. No se anima con movimiento reducido ni
    // mientras suena la intro de las puertas (html[data-intro]), que ya hace aparecer la bienvenida por partes.
    const animateEntrance = () => {
        if (reducedMotion || !window.Motion || document.documentElement.dataset.intro) {
            return;
        }
        const blocks = document.querySelectorAll('main > *');
        if (blocks.length > 0) {
            Motion.animate(blocks, { opacity: [0, 1], y: [8, 0] },
                { duration: 0.3, ease: 'easeOut', delay: Motion.stagger(0.04) });
        }
    };
    document.addEventListener('DOMContentLoaded', animateEntrance);

    // Navegación con hx-boost (#126): htmx sustituye el <body> sin cargar la página, así que la entrada se anima aquí.
    document.addEventListener('htmx:afterSettle', (event) => {
        if (event.detail.target === document.body) {
            animateEntrance();
        }
    });

    // Operaciones de cuenta con htmx (#125): el servidor responde el panel de la cuenta (#account-panel) y htmx lo
    // sustituye dentro de una transición de vista. Con movimiento reducido no hay transición ni animaciones.
    document.addEventListener('htmx:beforeTransition', (event) => {
        if (reducedMotion) {
            event.preventDefault();
        }
    });

    // Tras una operación (el panel trae un aviso de éxito o de rechazo), Motion resalta el saldo y el movimiento nuevo.
    document.addEventListener('htmx:afterSettle', (event) => {
        const panel = document.getElementById('account-panel');
        if (reducedMotion || !window.Motion || !panel || !panel.contains(event.detail.elt)) {
            return;
        }
        if (!panel.querySelector('.alert-success, .alert-warning')) {
            return;
        }
        const balance = panel.querySelector('.balance');
        if (balance) {
            Motion.animate(balance, { scale: [0.92, 1], opacity: [0.4, 1] }, { duration: 0.4, ease: 'easeOut' });
        }
        const newest = panel.querySelector('.movement');
        if (newest) {
            Motion.animate(newest, { opacity: [0, 1], x: [-12, 0] }, { duration: 0.35, delay: 0.1, ease: 'easeOut' });
        }
    });

    // Errores accesibles (#145): los formularios usan novalidate y el servidor devuelve la página (o el panel de la cuenta)
    // con los errores, así que el navegador no mueve el foco. Se lleva al primer campo erróneo, que el lector de pantalla
    // anuncia con su mensaje (aria-describedby); si el error es del formulario entero, a su aviso. Sin errores, no se toca
    // el foco (gana el autofocus de la página).
    const focusFirstError = () => {
        const field = document.querySelector('[aria-invalid="true"]');
        if (field) {
            field.focus();
            return;
        }
        const alert = document.querySelector('form .alert[role="alert"], .card > .alert[role="alert"]');
        if (alert) {
            alert.tabIndex = -1;
            alert.focus();
        }
    };
    document.addEventListener('DOMContentLoaded', focusFirstError);
    document.addEventListener('htmx:afterSettle', focusFirstError);

    // htmx pide HTML, como el navegador al navegar: así un error genérico llega como página y no como JSON (#126).
    document.addEventListener('htmx:configRequest', (event) => {
        event.detail.headers.Accept = 'text/html';
    });

    // Idioma de la página (#223, ADR 0029): al navegar, htmx solo cambia el <body>, así que el lang de <html> se quedaría
    // con el idioma anterior tras usar el selector y el lector de pantalla leería el texto nuevo con la voz del viejo. Se
    // copia el de la página que llega, si trae una completa.
    document.addEventListener('htmx:beforeSwap', (event) => {
        const lang = /<html\b[^>]*\blang="([^"]+)"/i.exec(event.detail.xhr.responseText)?.[1];
        if (lang) {
            document.documentElement.lang = lang;
        }
    });

    // htmx no pinta las respuestas de error. Si el servidor devuelve una página de error (las propias 403 y 404, o la de
    // Spring para el resto), sustituye al contenido de la página, como haría el navegador sin JavaScript al navegar a
    // ella, en vez de dejar el clic sin respuesta (#125, ampliado a todos los errores con la navegación de #126).
    document.addEventListener('htmx:beforeSwap', (event) => {
        const { xhr } = event.detail;
        if (xhr.status >= 400 && /<html/i.test(xhr.responseText)) {
            event.detail.shouldSwap = true;
            event.detail.target = document.body;
            event.detail.swapOverride = 'innerHTML';
        }
    });

    // Botón «Mostrar contraseña» (#146, fragments/password-toggle), sin Alpine.js (#206, CSP). Va oculto en el HTML:
    // se muestra al cargar la página y en cada contenido que inserta htmx (htmx:load llega para los dos), así que sin
    // JavaScript no aparece. Los clics se escuchan en el documento para que valga también en lo que htmx sustituye.
    const revealPasswordToggles = (root) => {
        root.querySelectorAll?.('[data-password-toggle][hidden]').forEach((button) => {
            button.hidden = false;
        });
    };
    document.addEventListener('DOMContentLoaded', () => revealPasswordToggles(document));
    document.addEventListener('htmx:load', (event) => revealPasswordToggles(event.target));
    document.addEventListener('click', (event) => {
        const button = event.target.closest?.('[data-password-toggle]');
        const field = button && document.getElementById(button.getAttribute('aria-controls'));
        if (!field) {
            return;
        }
        const shown = button.getAttribute('aria-pressed') !== 'true';
        field.type = shown ? 'text' : 'password';
        button.setAttribute('aria-pressed', String(shown));
        button.classList.toggle('active', shown);
        button.querySelectorAll('[data-shown]').forEach((icon) => {
            icon.hidden = icon.dataset.shown !== String(shown);
        });
    });

    // Acciones del detalle de cuenta (#124): los <details> se abren solos sin JavaScript; con él, abrir uno cierra los demás
    // del mismo contenedor, también las secundarias (#206, sin Alpine.js). toggle no se propaga: se escucha en captura.
    document.addEventListener('toggle', (event) => {
        const opened = event.target;
        const panels = opened instanceof HTMLDetailsElement && opened.open && opened.closest('[data-action-panels]');
        if (!panels) {
            return;
        }
        panels.querySelectorAll('details[open]').forEach((panel) => {
            if (panel !== opened) {
                panel.open = false;
            }
        });
    }, true);
})();
