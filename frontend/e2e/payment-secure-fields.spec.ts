import { expect, test, type Response } from '@playwright/test';
import { randomBytes, randomInt } from 'node:crypto';

test('Los campos seguros de tarjeta cargan sin CSP ni excepciones y aceptan datos de prueba', async ({ page }, testInfo) => {
  test.skip(testInfo.project.name !== 'chrome-desktop', 'La validación real de Mercado Pago se ejecuta una vez en Chrome desktop');

  const browserErrors: Array<{ type: 'console' | 'pageerror'; detail: string }> = [];
  const cspInlineHashes = new Set<string>();
  let paymentPostCount = 0;
  let paymentTokenReached = false;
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
  page.on('request', request => {
    if (request.method() === 'POST' && request.url().includes('/api/v1/pagos/mercadopago/tarjeta')) {
      paymentPostCount++;
    }
  });
  await page.route('**/api/v1/pagos/mercadopago/tarjeta', async route => {
    const payload = route.request().postDataJSON() as { token?: string };
    paymentTokenReached = typeof payload.token === 'string' && payload.token.length > 0;
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({
        estado: 'PENDIENTE_WEBHOOK',
        paymentId: 'PAY-PLAYWRIGHT-INTERCEPTED',
        citaId: 1,
        monto: 35,
        mensaje: 'Solicitud interceptada por la prueba antes del backend.'
      })
    });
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
              let settings;
              let mountedInput;
              const listeners = { validityChange: [], error: [] };
              let lastBin = '';
              const emitValidity = input => {
                const digits = input.value.replace(/\\D/g, '');
                let errorMessages = [];
                if (name === 'cardNumber' && settings?.length && digits.length !== settings.length) {
                  errorMessages = [{ cause: 'invalid_length', message: 'cardNumber length is invalid' }];
                } else if (name === 'expirationDate') {
                  const date = /^(\\d{2})\\/(\\d{2,4})$/.exec(input.value);
                  if (!date) errorMessages = [{ cause: 'invalid_length', message: 'expirationDate length is invalid' }];
                  else if (Number(date[1]) < 1 || Number(date[1]) > 12) {
                    errorMessages = [{ cause: 'invalid_value', message: 'expirationMonth should be a value from 1 to 12.' }];
                  } else if (date[2].length !== 2) {
                    errorMessages = [{ cause: 'invalid_length', message: 'expirationYear should have two digits' }];
                  } else if (Number(date[2]) < 27) {
                    errorMessages = [{ cause: 'invalid_value', message: 'expirationYear is expired' }];
                  }
                } else if (name === 'securityCode' && settings?.length && digits.length !== settings.length) {
                  errorMessages = [{ cause: 'invalid_length', message: 'securityCode length is invalid' }];
                }
                listeners.validityChange.forEach(callback => callback({ field: name, errorMessages }));
              };
              return {
                mount: target => {
                  const iframe = document.createElement('iframe');
                  iframe.title = options.placeholder;
                  iframe.srcdoc = '<!doctype html><html><body style="margin:0"><input aria-label="' + options.placeholder + '" style="box-sizing:border-box;width:100%;height:44px;border:0;font:14px sans-serif"></body></html>';
                  iframe.addEventListener('load', () => {
                    const input = iframe.contentDocument?.querySelector('input');
                    mountedInput = input;
                    input?.addEventListener('input', () => {
                      if (name === 'cardNumber') {
                        const bin = input.value.replace(/\\D/g, '').slice(0, 6);
                        if (bin !== lastBin) { lastBin = bin; binChange?.({ bin: bin.length === 6 ? bin : '' }); }
                      }
                      emitValidity(input);
                    });
                  });
                  document.getElementById(target).appendChild(iframe);
                },
                unmount: () => {},
                update: properties => {
                  if (properties.settings) { settings = properties.settings; if (mountedInput) emitValidity(mountedInput); }
                },
                on: (event, callback) => {
                  if (event === 'binChange') binChange = callback;
                  else if (event === 'validityChange' || event === 'error') listeners[event].push(callback);
                }
              };
            },
            createCardToken: async () => ({ id: 'local-token-not-submitted' })
          };
        }
        getPaymentMethods({ bin }) {
          const amex = bin.startsWith('37');
          return Promise.resolve({ results: [{
            id: amex ? 'amex' : 'visa',
            name: amex ? 'American Express' : 'Visa',
            settings: [{
              card_number: { length: amex ? 15 : 16, validation: 'standard' },
              security_code: { mode: 'mandatory', length: amex ? 4 : 3 }
            }]
          }] });
        }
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

  const apiUrl = (path: string) => new URL(`/api/v1/${path}`, page.url()).toString();
  const specialtiesResponse = await page.request.get(apiUrl('especialidades'));
  expect(specialtiesResponse.ok()).toBeTruthy();
  const specialties = await specialtiesResponse.json() as Array<{ id: number; nombre: string }>;
  const specialty = specialties.find(item => item.nombre.normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLowerCase() === 'pediatria general');
  expect(specialty).toBeDefined();
  const doctorsResponse = await page.request.get(apiUrl(`especialidades/${specialty!.id}/medicos`));
  expect(doctorsResponse.ok()).toBeTruthy();
  const doctors = await doctorsResponse.json() as Array<{ id: number; nombre: string }>;
  expect(doctors.length).toBeGreaterThan(0);

  let availableSlot: { id: number } | undefined;
  for (let dayOffset = 1; dayOffset <= 60 && !availableSlot; dayOffset++) {
    const date = new Date();
    date.setHours(12, 0, 0, 0);
    date.setDate(date.getDate() + dayOffset);
    const candidateDate = `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')}`;
    const responses = await Promise.all(doctors.map(doctor =>
      page.request.get(apiUrl(`medicos/${doctor.id}/horarios?fecha=${candidateDate}`))));
    for (const response of responses) expect(response.ok()).toBeTruthy();
    const slotLists = await Promise.all(responses.map(response => response.json() as Promise<Array<{ id: number }>>));
    availableSlot = slotLists.find(slots => slots.length > 0)?.[0];
  }
  expect(availableSlot, 'No hay horarios disponibles de Pediatría en los próximos 60 días').toBeDefined();

  const reserveCsrf = await page.request.get(apiUrl('csrf'));
  expect(reserveCsrf.ok()).toBeTruthy();
  const reserveCookie = (await page.context().cookies()).find(cookie => cookie.name === 'XSRF-TOKEN');
  expect(reserveCookie).toBeDefined();
  const appointmentResponse = await page.request.post(apiUrl('citas'), {
    headers: { 'X-XSRF-TOKEN': decodeURIComponent(reserveCookie!.value) },
    data: { horarioId: availableSlot!.id, especialidadId: specialty!.id }
  });
  expect(appointmentResponse.ok()).toBeTruthy();
  const appointment = await appointmentResponse.json() as { id: number };
  appointmentId = String(appointment.id);
  paymentConfigPromise = page.waitForResponse(response =>
    response.url().includes('/api/v1/pagos/mercadopago/configuracion') && response.ok());
  watchingPayment = true;
  await page.goto(`/citas/${appointmentId}/pago`);
  await paymentConfigPromise;
  try {
    await expect(page.locator('#payment-title')).toHaveText('Completa tu pago');
    const configResponse = await paymentConfigPromise!;
    const paymentConfig = await configResponse.json() as { tarjetaDisponible: boolean; publicKey?: string };
    const policy = await page.locator('meta[http-equiv="Content-Security-Policy"]').getAttribute('content') ?? '';
    expect(paymentConfig.tarjetaDisponible).toBeTruthy();
    const scriptPolicies = policy.split(';').filter(directive => /^\s*script-src(?:-elem)?\s/.test(directive)).join(';');
    expect(scriptPolicies).toContain("'sha256-6HzVyTiyK0zfehyFWqo6CjAsAtlFZtHla8AcxS5CBH8='");
    expect(scriptPolicies).not.toContain("'unsafe-inline'");
    expect(scriptPolicies).not.toContain('*');
    await expect(page.locator('#mp-card-number iframe')).toBeVisible({ timeout: 30_000 });
    await expect(page.locator('#mp-card-expiry iframe')).toBeVisible({ timeout: 30_000 });
    await expect(page.locator('#mp-card-security iframe')).toBeVisible({ timeout: 30_000 });

    const frames = ['#mp-card-number iframe', '#mp-card-expiry iframe', '#mp-card-security iframe'];
    const heights: number[] = [];
    for (const selector of frames) {
      const box = await page.locator(selector).boundingBox();
      heights.push(Math.round(box?.height ?? 0));
    }

    expect(policy).toContain('https://secure-fields.mercadopago.com');
    expect(policy).toContain('https://api-static.mercadopago.com');
    expect(heights.every(height => height >= 44 && height <= 48)).toBeTruthy();

    for (const selector of frames) {
      const visibleField = page.frameLocator(selector).locator('input:visible');
      await expect(visibleField).toHaveCount(1);
      await expect(visibleField).toBeVisible();
    }

    await page.locator('#payer-name').fill('APRO');
    const numberInput = page.frameLocator('#mp-card-number iframe').locator('input:visible');
    const expiryInput = page.frameLocator('#mp-card-expiry iframe').locator('input:visible');
    const securityInput = page.frameLocator('#mp-card-security iframe').locator('input:visible');

    await numberInput.fill('40091753280617666666');
    await expect.poll(async () => {
      const digits = (await numberInput.inputValue()).replace(/\D/g, '').length;
      return digits <= 16 || await page.locator('#card-number-error').isVisible();
    }).toBeTruthy();
    const enteredCardDigits = (await numberInput.inputValue()).replace(/\D/g, '').length;
    if (enteredCardDigits > 16) await expect(page.locator('#card-number-error')).toContainText('16 dígitos');
    else expect(enteredCardDigits).toBe(16);
    await expect(page.locator('.payment-submit')).toBeDisabled();

    await numberInput.fill('4009175328061766');
    await expiryInput.fill('13/0000');
    await securityInput.fill('123');
    await expect(page.locator('#card-expiry-error')).toContainText('01 y 12');
    await expect(page.locator('.payment-submit')).toBeDisabled();

    await expiryInput.fill('13/30');
    await expect(page.locator('#card-expiry-error')).toContainText('01 y 12');
    await expect(page.locator('.payment-submit')).toBeDisabled();

    await expiryInput.fill('11/2030');
    await expect.poll(async () => {
      const value = await expiryInput.inputValue();
      const error = await page.locator('#card-expiry-error').textContent() ?? '';
      return !/\/\d{4}$/.test(value) || error.includes('dos dígitos');
    }).toBeTruthy();
    const expiryWithLongYear = await expiryInput.inputValue();
    if (/\/\d{4}$/.test(expiryWithLongYear)) await expect(page.locator('#card-expiry-error')).toContainText('dos dígitos');
    await expect(page.locator('.payment-submit')).toBeDisabled();

    await expiryInput.fill('11/30');
    await securityInput.fill('1234');
    await expect.poll(async () => {
      const digits = (await securityInput.inputValue()).replace(/\D/g, '').length;
      return digits <= 3 || await page.locator('#card-security-error').isVisible();
    }).toBeTruthy();
    const enteredSecurityDigits = (await securityInput.inputValue()).replace(/\D/g, '').length;
    if (enteredSecurityDigits > 3) {
      await expect(page.locator('#card-security-error')).toContainText('3 dígitos');
      await expect(page.locator('.payment-submit')).toBeDisabled();
    } else {
      expect(enteredSecurityDigits).toBe(3);
    }

    await numberInput.fill('371180303257522');
    await expect.poll(async () => {
      const digits = (await numberInput.inputValue()).replace(/\D/g, '').length;
      return digits <= 15 || await page.locator('#card-number-error').isVisible();
    }).toBeTruthy();
    const amexNumberDigits = (await numberInput.inputValue()).replace(/\D/g, '').length;
    if (amexNumberDigits > 15) await expect(page.locator('#card-number-error')).toContainText('15 dígitos');
    else expect(amexNumberDigits).toBe(15);
    await expect(page.locator('.credit-card-3d__brand')).toContainText('American Express');
    await securityInput.fill('123');
    await expect(page.locator('#card-security-error')).toContainText('4 dígitos');
    await expect(page.locator('.payment-submit')).toBeDisabled();

    await securityInput.fill('1234');
    await expect.poll(() => page.locator('.payment-submit').isEnabled()).toBeTruthy();

    await expiryInput.fill('11/30');
    await expect(page.locator('#payer-name')).toHaveValue('APRO');
    await expect(page.locator('.payment-submit')).toBeEnabled();

    await page.locator('.payment-submit').click();
    await expect.poll(() => paymentTokenReached).toBeTruthy();
    await expect.poll(() => paymentPostCount).toBe(1);

    const cspAfterTyping: Array<{ directive: string; blocked: string; sourceHost: string; line: number }> = [];
    for (const frame of page.frames()) {
      try {
        cspAfterTyping.push(...await frame.evaluate(() =>
          (window as Window & { __sigesmedCspViolations?: Array<{ directive: string; blocked: string; sourceHost: string; line: number }> }).__sigesmedCspViolations ?? []));
      } catch { /* Cross-origin frames can navigate during collection. */ }
    }
    expect.soft(cspAfterTyping, `CSP violation(s); inline script hashes observed: ${[...cspInlineHashes].join(', ') || 'none'}`).toEqual([]);
    expect.soft(browserErrors).toEqual([]);
    expect(paymentPostCount).toBe(1);
  } finally {
    if (appointmentId && !page.isClosed()) {
      await page.goto('/paciente/citas').catch(() => {});
      await page.locator('table.sg-table tbody tr').first().waitFor({ state: 'visible', timeout: 15_000 }).catch(() => {});
      const cancel = page.locator('table.sg-table button.sg-action-danger', { hasText: 'Cancelar' }).first();
      if (await cancel.count()) await cancel.click().catch(() => {});
    }
  }
});
