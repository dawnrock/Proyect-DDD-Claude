#!/usr/bin/env node
// Grabaciones de la demo de producto (#192): un clip por fotograma, con Playwright, en
// portfolio/video/demo-producto/clips/NN-<nombre>.mp4 (fuera de git). Grabación mixta (decisión del usuario del
// 04-12-2026): lo público en Render (la intro, las puertas, el selector de idioma y la pantalla de Auth0, sin escribir
// nada en ella) y lo que va tras el inicio de sesión, en local con el perfil demo (el mismo código, datos ficticios y
// la contraseña pública «demo» del README). Ningún otro secreto: el inicio de sesión con Auth0 necesitaría escribir la
// contraseña de un usuario de prueba en el navegador.
//
//   ./mvnw spring-boot:run          (en otra terminal: la app en local, recién arrancada, con el perfil demo)
//   node portfolio/video/demo-producto/capture.mjs [--only 05,06]
//
// Requisitos: Playwright y Chromium del contenedor (require('playwright')), ffmpeg y acceso a Render.

import { spawnSync } from 'node:child_process';
import { mkdirSync, readdirSync, renameSync, rmSync } from 'node:fs';
import { createRequire } from 'node:module';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const require = createRequire(import.meta.url);
const { chromium } = require('playwright');

const videoDir = dirname(fileURLToPath(import.meta.url));
const clipsDir = join(videoDir, 'clips');
const RENDER = 'https://proyect-ddd-claude.onrender.com';
const LOCAL = 'http://localhost:8080';
/**
 * Lo que se ve: la web a 1920×1080 con zoom CSS de 1,5 (se maqueta como en una pantalla de 1280 px, a un tamaño
 * legible, pero se dibuja nítida a 1920): la grabación de Playwright no aplica el deviceScaleFactor.
 */
const VIEW = { viewport: { width: 1920, height: 1080 } };
const ZOOM = 1.5;
const SIZE = { width: 1920, height: 1080 };
/** Segundos que se graban de más al final de cada clip: la escena congela el último fotograma si la voz es más larga. */
const TAIL = 4000;

function fail(message) {
  console.error(`capture: ${message}`);
  process.exit(2);
}

async function up(base) {
  for (let i = 0; i < 30; i += 1) {
    try {
      const response = await fetch(`${base}/actuator/health`);
      if (response.ok) return;
    } catch {
      // Render duerme en el plan gratuito: la primera petición puede tardar un minuto
    }
    await new Promise((resolve) => setTimeout(resolve, 3000));
  }
  fail(`${base} no responde (/actuator/health)`);
}

/** Un puntero visible: la grabación sin cabeza no dibuja el ratón. */
const CURSOR = `
  addEventListener('DOMContentLoaded', () => {
    document.documentElement.style.zoom = '${ZOOM}';
    const dot = document.createElement('div');
    dot.style.cssText = 'position:fixed;z-index:2147483647;width:22px;height:22px;margin:-11px 0 0 -11px;border-radius:50%;'
      + 'background:rgba(255,255,255,.85);border:2px solid #212529;pointer-events:none;left:-40px;top:-40px;transition:transform .12s';
    document.body.appendChild(dot);
    addEventListener('mousemove', (e) => { dot.style.left = e.clientX + 'px'; dot.style.top = e.clientY + 'px'; }, true);
    addEventListener('mousedown', () => { dot.style.transform = 'scale(.7)'; }, true);
    addEventListener('mouseup', () => { dot.style.transform = 'scale(1)'; }, true);
  });`;

const pause = (page, ms) => page.waitForTimeout(ms);

/** Mueve el puntero hasta el elemento, como una persona, y hace clic. */
async function press(page, locator) {
  const target = page.locator(`${locator} >> visible=true`).first();
  await target.scrollIntoViewIfNeeded();
  const box = await target.boundingBox();
  await page.mouse.move(box.x + box.width / 2, box.y + box.height / 2, { steps: 25 });
  await pause(page, 250);
  await target.click();
}

async function type(page, locator, text) {
  await press(page, locator);
  await page.locator(locator).fill('');
  await page.locator(locator).pressSequentially(text, { delay: 90 });
  await pause(page, 300);
}

/** Abre el desplegable de una operación, escribe el importe y la confirma. */
async function operate(page, action, fields) {
  await press(page, `#${action}-action summary`);
  await pause(page, 600);
  for (const [field, value] of fields) await type(page, `#${action}-${field}`, value);
  await press(page, `#${action}-action button[type=submit]`);
  await page.waitForLoadState('networkidle');
  await pause(page, 2200);
}

/** El IBAN completo de la cuenta de grace, el destino de la transferencia. */
async function graceIban(browser) {
  const context = await browser.newContext(VIEW);
  const page = await context.newPage();
  await signIn(page, 'grace', false);
  const iban = (await page.locator('text=/ES\\d{22}/').first().textContent()).match(/ES\d{22}/)[0];
  await context.close();
  return iban;
}

async function signIn(page, username, slowly) {
  await page.goto(`${LOCAL}/login?form&lang=es`, { waitUntil: 'networkidle' });
  if (slowly) {
    await pause(page, 800);
    await type(page, 'input[name=username]', username);
    await type(page, 'input[name=password]', 'demo');
    await press(page, 'button[type=submit]');
  } else {
    await page.fill('input[name=username]', username);
    await page.fill('input[name=password]', 'demo');
    await page.click('button[type=submit]');
  }
  await page.waitForLoadState('networkidle');
  // Los clips cuentan con los datos de demostración recién cargados: ada con una sola cuenta, que abre al entrar
  if (username === 'ada' && (await page.locator('#deposit-action').count()) === 0) {
    fail('ada no llega al detalle de su cuenta: reinicia la app (los clips necesitan los datos de demostración de inicio)');
  }
}

const SEGMENTS = [
  { id: '01', name: 'intro', base: RENDER, start: '/login?lang=es', async act(page) { await pause(page, 9000); } },
  { id: '02', name: 'languages', base: RENDER, start: '/login?lang=es', settle: 8500, async act(page) {
    await pause(page, 1200);
    for (const language of ['English', 'Català', 'Euskara', 'Español']) {
      await press(page, `a:has-text("${language}")`);
      await page.waitForLoadState('networkidle');
      await pause(page, 1800);
    }
  } },
  { id: '03', name: 'auth0', base: RENDER, start: '/login?lang=es', settle: 8500, async act(page) {
    await pause(page, 1000);
    await press(page, 'a:has-text("Quiero ser cliente")');
    await page.waitForLoadState('networkidle');
    await pause(page, 5000);
  } },
  { id: '04', name: 'account', base: LOCAL, start: '/login?form&lang=es', fresh: true, async act(page) {
    await pause(page, 800);
    await type(page, 'input[name=username]', 'ada');
    await type(page, 'input[name=password]', 'demo');
    await press(page, 'button[type=submit]');
    await page.waitForLoadState('networkidle');
    await pause(page, 4000);
  } },
  { id: '05', name: 'deposit-withdrawal', base: LOCAL, start: (shared) => `${shared.account}?lang=es`, async act(page) {
    await pause(page, 800);
    await operate(page, 'deposit', [['amount', '250']]);
    await operate(page, 'withdrawal', [['amount', '100']]);
  } },
  { id: '06', name: 'rejected', base: LOCAL, start: (shared) => `${shared.account}?lang=es`, async act(page) {
    await pause(page, 800);
    await operate(page, 'withdrawal', [['amount', '5000']]);
    await pause(page, 1500);
  } },
  { id: '07', name: 'transfer', base: LOCAL, start: (shared) => `${shared.account}?lang=es`, async act(page, context) {
    await pause(page, 800);
    await operate(page, 'transfer', [['target', context.iban], ['amount', '150']]);
  } },
  { id: '08', name: 'another-languages', base: LOCAL, start: (shared) => `${shared.account}?lang=es`, async act(page) {
    await pause(page, 800);
    await press(page, 'a:has-text("Abrir otra cuenta")');
    await page.waitForLoadState('networkidle');
    await type(page, '#initialDeposit', '500');
    await press(page, 'form[action$="/accounts/another"] button[type=submit]');
    await page.waitForLoadState('networkidle');
    await pause(page, 2000);
    for (const language of ['English', 'Català', 'Euskara']) {
      await press(page, `a:has-text("${language}")`);
      await page.waitForLoadState('networkidle');
      await pause(page, 2000);
    }
  } },
];

async function main() {
  const onlyIndex = process.argv.indexOf('--only');
  const only = onlyIndex >= 0 ? process.argv[onlyIndex + 1].split(',') : null;
  const segments = SEGMENTS.filter((s) => !only || only.includes(s.id));
  if (segments.some((s) => s.base === RENDER)) await up(RENDER);
  if (segments.some((s) => s.base === LOCAL)) await up(LOCAL);
  mkdirSync(clipsDir, { recursive: true });
  const browser = await chromium.launch();
  const shared = { iban: segments.some((s) => s.id === '07') ? await graceIban(browser) : null };

  // La sesión local de ada se abre sin grabar justo antes del primer clip que empieza dentro (después del clip del
  // inicio de sesión: una sesión nueva del mismo usuario caduca la anterior) y la heredan los siguientes
  let storageState;
  async function adaSession() {
    const context = await browser.newContext(VIEW);
    const page = await context.newPage();
    await signIn(page, 'ada', false);
    // Tras el inicio de sesión, ada llega al detalle de su cuenta: los clips empiezan ahí
    shared.account = new URL(page.url()).pathname;
    storageState = await context.storageState();
    await context.close();
  }

  for (const segment of segments) {
    if (segment.base === LOCAL && !segment.fresh && !storageState) await adaSession();
    const raw = join(clipsDir, `raw-${segment.id}`);
    rmSync(raw, { recursive: true, force: true });
    const context = await browser.newContext({ ...VIEW, recordVideo: { dir: raw, size: SIZE },
      ...(segment.base === LOCAL && !segment.fresh ? { storageState } : {}) });
    await context.addInitScript(CURSOR);
    const page = await context.newPage();
    const opened = Date.now();
    const start = typeof segment.start === 'function' ? segment.start(shared) : segment.start;
    await page.goto(segment.base + start, { waitUntil: 'networkidle' });
    // La grabación empieza con la página en blanco: el clip se recorta desde que la página está cargada y, si el
    // clip no es el de la intro, desde que la intro del logo ha terminado (settle)
    if (segment.settle) await pause(page, segment.settle);
    const ready = (Date.now() - opened) / 1000;
    await segment.act(page, shared);
    if (segment.fresh) {
      // El clip del inicio de sesión deja abierta la sesión de ada: la heredan los siguientes
      shared.account = new URL(page.url()).pathname;
      storageState = await context.storageState();
    }
    await pause(page, TAIL);
    await context.close();
    const [webm] = readdirSync(raw).filter((f) => f.endsWith('.webm'));
    const out = join(clipsDir, `${segment.id}-${segment.name}.mp4`);
    const convert = spawnSync('ffmpeg', ['-v', 'error', '-y', '-ss', String(ready), '-i', join(raw, webm), '-an', '-c:v', 'libx264',
      '-crf', '18', '-pix_fmt', 'yuv420p', '-r', '30', '-movflags', '+faststart', `${out}.tmp.mp4`], { encoding: 'utf8' });
    if (convert.status !== 0) fail(`ffmpeg no pudo convertir ${segment.name}: ${convert.stderr}`);
    renameSync(`${out}.tmp.mp4`, out);
    rmSync(raw, { recursive: true, force: true });
    const probe = spawnSync('ffprobe', ['-v', 'error', '-show_entries', 'format=duration', '-of', 'csv=p=0', out], { encoding: 'utf8' });
    console.log(`capture: ${segment.id}-${segment.name}.mp4 · ${Number(probe.stdout).toFixed(1)} s`);
  }
  await browser.close();
}

main().catch((error) => fail(error.message));
