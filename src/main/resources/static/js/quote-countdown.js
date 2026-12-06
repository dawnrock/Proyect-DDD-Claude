// Ingreso en otra divisa con cotización (#257). Mejora progresiva: sin JavaScript la web funciona igual. Con delegación en
// document, para que valga también en lo que htmx intercambia (ADR 0016; CSP, ADR 0025: nada en línea).
(() => {
    'use strict';

    // La cuenta atrás parte de los segundos que escribe el servidor con su reloj (data-seconds), no de la hora del
    // navegador. Solo deshabilita «Aceptar» y ofrece volver a cotizar: la caducidad la decide siempre el servidor (R35).
    const startCountdown = (panel) => {
        if (panel.dataset.counting) {
            return;
        }
        panel.dataset.counting = 'true';
        const remaining = panel.querySelector('[data-quote-remaining]');
        const accept = panel.querySelector('[data-quote-accept]');
        const expired = panel.querySelectorAll('[data-quote-expired]');
        const startedAt = performance.now();
        const total = Number.parseInt(panel.dataset.seconds, 10) || 0;

        const tick = () => {
            if (!panel.isConnected) {
                clearInterval(timer);
                return;
            }
            const left = Math.max(0, total - Math.floor((performance.now() - startedAt) / 1000));
            if (remaining) {
                remaining.textContent = remaining.dataset.pattern.replace('{0}', left);
            }
            if (left === 0) {
                clearInterval(timer);
                if (accept) {
                    accept.disabled = true;
                }
                expired.forEach((element) => { element.hidden = false; });
            }
        };
        const timer = setInterval(tick, 500);
        tick();
    };

    // El formulario de ingreso envía a /deposits en la divisa de la cuenta y a /currency-quotes en otra: se elige con la
    // divisa seleccionada, sin consultar nada al servidor. Sin JavaScript se ven los dos botones.
    const syncDepositForm = (select) => {
        const form = select.closest('[data-deposit-form]');
        if (!form) {
            return;
        }
        const foreign = select.selectedOptions[0]?.dataset.foreign === 'true';
        const url = foreign ? form.dataset.quoteUrl : form.dataset.depositUrl;
        form.setAttribute('action', url);
        form.setAttribute('hx-post', url);
        form.querySelector('[data-deposit-submit]').hidden = foreign;
        form.querySelector('[data-quote-submit]').hidden = !foreign;
    };

    const init = (root) => {
        root.querySelectorAll('[data-quote-countdown]').forEach(startCountdown);
        root.querySelectorAll('[data-deposit-currency]').forEach(syncDepositForm);
    };

    document.addEventListener('DOMContentLoaded', () => init(document));
    document.addEventListener('htmx:load', (event) => init(event.target));
    document.addEventListener('change', (event) => {
        if (event.target.matches?.('[data-deposit-currency]')) {
            syncDepositForm(event.target);
        }
    });
})();
