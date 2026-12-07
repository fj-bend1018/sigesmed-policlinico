import { expect, test, type Response } from '@playwright/test';
import { randomBytes, randomInt } from 'node:crypto';

test('Los campos seguros de tarjeta cargan sin CSP ni excepciones y aceptan datos de prueba', async ({ page }, testInfo) => {
  test.skip(testInfo.project.name !== 'chrome-desktop', 'La validación real de Mercado Pago se ejecuta una vez en Chrome desktop');

  const browserErrors: Array<{ type: 'console' | 'pageerror'; detail: string }> = [];
  const failedApiRequests: string[] = [];
  const cspInlineHashes = new Set<string>();
  let paymentPostCount = 0;
  let watchingPayment = false;
  page.on('console', message => {
    if (watchingPayment && message.type() === 'error') {
      const url = message.location().url ? new URL(message.location().url).host : 'sin-origen';
      const detail = message.text();
      for (const hash of detail.match(/sha256-[A-Za-z0-9+/=]+/g) ?? []) cspInlineHashes.add(hash);
      browserErrors.push({ type: 'console', detail: `${url}: ${detail}` });
    }
  });
  page.on('pageerror', error => {
    if (watchingPayment) browserErrors.push({ type: 'pageerror', detail: error.name });
  });
  page.on('requestfailed', request => {
    if (request.url().includes('/api/v1/')) {
      const url = new URL(request.url());
      failedApiRequests.push(`${request.method()} ${url.host}${url.pathname}: ${request.failure()?.errorText ?? 'unknown'}`);
    }
  });
  page.on('request', request => {
    if (request.method() === 'POST' && request.url().includes('/api/v1/pagos/mercadopago/tarjeta')) {
      paymentPostCount++;
    }
  });
  await page.addInitScript(() => {
    const w = window as Window & { __sigesmedCspViolations?: Array<{ directive: string; blocked: string; sourceHost: string; line: number }> };
    w.__sigesmedCspViolations ??= [];
    window.addEventListener('securitypolicyviolation', event => {
      let sourceHost = '';
      try { sourceHost = new URL(event.sourceFile).host; } catch { /* Inline sources have no URL. */ }
      w.__sigesmedCspViolations!.push({ directive: event.violatedDirective, blocked: event.blockedURI, sourceHost, line: event.lineNumber });
    });
  });

  const seed = randomBytes(4).toString('hex');
  const dni = String(randomInt(10_000_000, 99_999_999));
  const password = randomBytes(9).toString('hex');
  const email = `mp.fields.${seed}@sigesmed.test`;
  let appointmentId = '';
  let paymentConfigPromise: Promise<Response> | null = null;
  page.on('dialog', dialog => dialog.accept());

  if (process.env['SIGESMED_E2E_MOCK_MP'] === '1') {
    await page.route('**/api/v1/pagos/mercadopago/configuracion**', route => route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({ tarjetaDisponible: true, publicKey: 'TEST-local-playwright-only', monto: 35 })
    }));
    await page.route('https://sdk.mercadopago.com/js/v2', route => route.fulfill({
      status: 200,
      contentType: 'application/javascript',
      body: `window.MercadoPago = class {
        constructor() {
          this.fields = {
            create: (name, options) => {
              let binChange;
              return {
                mount: target => {
                  const iframe = document.createElement('iframe');
                  iframe.title = options.placeholder;
                  iframe.srcdoc = '<!doctype html><html><body style="margin:0"><input aria-label="' + options.placeholder + '" style="box-sizing:border-box;width:100%;height:44px;border:0;font:14px sans-serif"></body></html>';
                  iframe.addEventListener('load', () => {
                    const input = iframe.contentDocument?.querySelector('input');
                    input?.addEventListener('input', () => {
                      if (name === 'cardNumber') binChange?.({ bin: input.value.slice(0, 6) });
                    });
                  });
                  document.getElementById(target).appendChild(iframe);
                },
                unmount: () => {},
                on: (event, callback) => { if (event === 'binChange') binChange = callback; }
              };
            },
            createCardToken: async () => ({ id: 'local-token-not-submitted' })
          };
        }
        getPaymentMethods() { return Promise.resolve({ results: [{ id: 'master', name: 'Mastercard' }] }); }
      };`
    }));
  }

  await page.route('**/api/v1/integraciones/dni/**', route => route.fulfill({
    status: 200,
    contentType: 'application/json',
    body: JSON.stringify({ nombres: 'Paciente', apellidoPaterno: 'Quispe', apellidoMaterno: 'Mendoza' })
  }));

  await page.goto('/registro');
  const csrfResponse = await page.request.get(new URL('/api/v1/csrf', page.url()).toString());
  if (!csrfResponse.ok()) {
    throw new Error(`No se pudo preparar el registro de la cuenta sintética; HTTP CSRF ${csrfResponse.status()}`);
  }
  const csrfCookie = (await page.context().cookies()).find(cookie => cookie.name === 'XSRF-TOKEN');
  if (!csrfCookie) throw new Error('No se recibió la cookie CSRF para preparar la cuenta sintética');
  const registrationResponse = await page.request.post(new URL('/api/v1/auth/registro', page.url()).toString(), {
    headers: { 'X-XSRF-TOKEN': decodeURIComponent(csrfCookie.value) },
    data: {
      nombre: 'Paciente',
      apellidoPaterno: 'APRO',
      apellidoMaterno: 'MercadoPago',
      dni,
      fechaNacimiento: '1996-05-14',
      genero: 'female',
      correo: email,
      celular: String(randomInt(100_000_000, 999_999_999)),
      clave: password
    }
  });
  if (!registrationResponse.ok()) {
    throw new Error(`No se pudo crear la cuenta sintética para la prueba; HTTP ${registrationResponse.status()}`);
  }

  await page.goto('/login');
  await page.locator('#identifier').fill(dni);
  await page.locator('#password').fill(password);
  await page.locator('button.sg-auth-submit').click();
  await page.waitForURL(/\/paciente\/citas/);

  await page.goto('/paciente/disponibilidad');
  await page.locator('.booking-specialty', { hasText: 'Pediatría general' }).click();
  await page.locator('button.booking-continue').click();
  await page.locator('.booking-doctor', { hasText: 'Carmen Rosa Salazar' }).first().click();
  await page.locator('button.booking-continue').click();

  let booked = false;
  const days = page.locator('.booking-calendar__day:not([disabled]):not(.is-outside)');
  for (let i = 0; i < Math.min(await days.count(), 12); i++) {
    await days.nth(i).click();
    await page.locator('button.booking-continue', { hasText: 'Ver horarios disponibles' }).click();
    await page.locator('.booking-loading').waitFor({ state: 'detached' }).catch(() => {});
    if (await page.locator('.booking-slots .booking-slot').count()) {
      await page.locator('.booking-slots .booking-slot').first().click();
      paymentConfigPromise = page.waitForResponse(response =>
        response.url().includes('/api/v1/pagos/mercadopago/configuracion') && response.ok());
      watchingPayment = true;
      await page.locator('button.booking-summary__action', { hasText: 'Confirmar cita' }).click();
      await page.waitForURL(/\/citas\/(\d+)\/pago/);
      await paymentConfigPromise;
      appointmentId = page.url().match(/\/citas\/(\d+)\/pago/)?.[1] ?? '';
      booked = true;
      break;
    }
    await page.locator('button.booking-back', { hasText: 'Cambiar fecha' }).click();
  }
  expect(booked).toBeTruthy();
  try {
    await expect(page.locator('#payment-title')).toHaveText('Completa tu pago');
    await expect(page.locator('#mp-card-number iframe')).toBeVisible({ timeout: 30_000 });
    await expect(page.locator('#mp-card-expiry iframe')).toBeVisible({ timeout: 30_000 });
    await expect(page.locator('#mp-card-security iframe')).toBeVisible({ timeout: 30_000 });

    const frames = ['#mp-card-number iframe', '#mp-card-expiry iframe', '#mp-card-security iframe'];
    const heights: number[] = [];
    for (const selector of frames) {
      const box = await page.locator(selector).boundingBox();
      heights.push(box?.height ?? 0);
    }

    const iframeOrigins = await page.locator('.mp-secure-field iframe').evaluateAll(nodes => nodes.map(node => {
      try { return new URL((node as HTMLIFrameElement).src).host; } catch { return 'sin-origen'; }
    }));
    const cspViolations: Array<{ directive: string; blocked: string; sourceHost: string; line: number }> = [];
    for (const frame of page.frames()) {
      try {
        cspViolations.push(...await frame.evaluate(() =>
          (window as Window & { __sigesmedCspViolations?: Array<{ directive: string; blocked: string; sourceHost: string; line: number }> }).__sigesmedCspViolations ?? []));
      } catch { /* A third-party frame may navigate while its CSP is being checked. */ }
    }
    const printableErrors = browserErrors.map(error => error.detail.replace(/(?:TEST|APP_USR)-[A-Za-z0-9-]+/g, '[CLAVE REDACTADA]'));
    console.log(JSON.stringify({ iframeOrigins, iframeHeights: heights, cspViolations, browserErrors: printableErrors }));

    const configResponse = await paymentConfigPromise!;
    const paymentConfig = await configResponse.json() as { tarjetaDisponible: boolean; publicKey?: string };
    const isTestPublicKey = paymentConfig.publicKey?.startsWith('TEST-') ?? false;
    const policy = await page.locator('meta[http-equiv="Content-Security-Policy"]').getAttribute('content') ?? '';
    const scriptPolicy = policy.split(';').find(directive => directive.trim().startsWith('script-src')) ?? '';
    console.log(JSON.stringify({ tarjetaDisponible: paymentConfig.tarjetaDisponible, testPublicKey: isTestPublicKey }));

    expect(paymentConfig.tarjetaDisponible).toBeTruthy();
    expect(policy).toContain('https://secure-fields.mercadopago.com');
    expect(policy).toContain('https://api-static.mercadopago.com');
    expect(scriptPolicy).not.toContain("'unsafe-inline'");
    expect(scriptPolicy).not.toContain('*');
    expect(cspViolations).toEqual([]);
    expect(browserErrors).toEqual([]);
    expect(heights.every(height => height >= 44 && height <= 48)).toBeTruthy();

    for (const selector of frames) {
      const visibleField = page.frameLocator(selector).locator('input:visible');
      await expect(visibleField).toHaveCount(1);
      await expect(visibleField).toBeVisible();
    }

    await page.locator('#payer-name').fill('APRO');
    await page.frameLocator('#mp-card-number iframe').locator('input:visible').fill('5031755734530604');
    await page.frameLocator('#mp-card-expiry iframe').locator('input:visible').fill('11/30');
    await page.frameLocator('#mp-card-security iframe').locator('input:visible').fill('123');
    await expect(page.locator('#payer-name')).toHaveValue('APRO');
    await expect(page.locator('.payment-submit')).toBeEnabled();

    const cspAfterTyping: Array<{ directive: string; blocked: string; sourceHost: string; line: number }> = [];
    for (const frame of page.frames()) {
      try {
        cspAfterTyping.push(...await frame.evaluate(() =>
          (window as Window & { __sigesmedCspViolations?: Array<{ directive: string; blocked: string; sourceHost: string; line: number }> }).__sigesmedCspViolations ?? []));
      } catch { /* Cross-origin frames can navigate during collection. */ }
    }
    console.log(JSON.stringify({ cspAfterTyping, inlineScriptHashes: [...cspInlineHashes], browserErrors: browserErrors.map(error => error.detail.replace(/(?:TEST|APP_USR)-[A-Za-z0-9-]+/g, '[CLAVE REDACTADA]')) }));
    expect(cspAfterTyping).toEqual([]);
    expect(browserErrors).toEqual([]);
    expect(paymentPostCount).toBe(0);
  } finally {
    if (appointmentId) {
      await page.goto('/paciente/citas');
      await page.locator('table.sg-table tbody tr').first().waitFor({ state: 'visible', timeout: 15_000 }).catch(() => {});
      const cancel = page.locator('table.sg-table button.sg-action-danger', { hasText: 'Cancelar' }).first();
      if (await cancel.count()) await cancel.click().catch(() => {});
    }
  }
});
