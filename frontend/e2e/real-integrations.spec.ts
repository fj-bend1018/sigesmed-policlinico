import { expect, Page, test } from '@playwright/test';

const DOCTOR_PASS = process.env['SIGESMED_RENDER_DOCTOR_PASSWORD'] || process.env['SIGESMED_DEV_DOCTOR_PASSWORD'] || 'doc123';

async function loginDoctor(page: Page) {
  await page.goto('/login');
  await page.locator('#identifier').fill('62948173');
  await page.locator('#password').fill(DOCTOR_PASS);
  await page.locator('button.sg-auth-submit').click();
  await page.waitForURL(/\/doctor\/agenda/);
}

test('Integraciones externas: RxNorm, Asistente Gemini/FAQ y Google Maps iframe', async ({ page }, testInfo) => {
  test.skip(testInfo.project.name !== 'chrome-desktop', 'Llamadas externas reales ejecutadas una vez en Chrome desktop');
  const consoleErrors: string[] = [];
  const pageErrors: string[] = [];
  page.on('console', msg => {
    if (msg.type() === 'error') {
      const source = msg.location().url;
      consoleErrors.push(`${source || 'origen desconocido'}: ${msg.text()}`);
    }
  });
  page.on('pageerror', err => pageErrors.push(String(err)));
  await page.addInitScript(() => {
    (window as any).__sigesmedCspViolations = [];
    window.addEventListener('securitypolicyviolation', event => {
      const violation = event as SecurityPolicyViolationEvent;
      (window as any).__sigesmedCspViolations.push({
        directive: violation.violatedDirective,
        blocked: violation.blockedURI,
        source: violation.sourceFile,
        line: violation.lineNumber
      });
    });
  });

  // Usa únicamente identidad sintética; RENIEC requiere un DNI de prueba autorizado.
  const uniqueSuffix = String(Date.now()).slice(-6);
  const patientDni = `7${uniqueSuffix}3`.slice(0, 8);
  const patientPass = 'RealApiTest123!';
  await page.goto('/registro');
  // Registro rápido del paciente para probar Asistente + Google Maps en su portal
  await page.locator('#dni').fill(patientDni);
  await page.locator('#name').fill('Camila');
  await page.locator('#lastName').fill('Vega');
  await page.locator('#secondLastName').fill('Soto');
  await page.locator('#birthDate').fill('1997-08-18');
  await page.locator('#celular').fill('987222333');
  await page.locator('#email').fill(`realapi.${patientDni}@sigesmed.test`);
  await page.locator('#newPassword').fill(patientPass);
  await page.locator('button.sg-gender-opt', { hasText: 'Femenino' }).click();
  await page.locator('button.sg-auth-submit').click();
  await page.waitForURL(/\/login\?registrado=1/);

  await page.locator('#identifier').fill(patientDni);
  await page.locator('#password').fill(patientPass);
  await page.locator('button.sg-auth-submit').click();
  await page.waitForURL(/\/paciente\/citas/);

  // 2. Asistente Gemini real en /paciente/ayuda
  await page.goto('/paciente/ayuda');
  let gemPromise = page.waitForResponse(r => r.url().includes('/api/v1/asistente/consultar'));
  await page.locator('#help-input').fill('¿Cuál es el horario de atención del policlínico en Ate?');
  await page.locator('button[type="submit"]', { hasText: 'Enviar' }).click();
  let gemRes = await gemPromise;
  expect(gemRes.status()).toBe(200);
  let gemJson = await gemRes.json();
  console.log('LIVE_GEMINI_RESULT_1=' + JSON.stringify({ fuente: gemJson.fuente, geminiActivo: gemJson.geminiActivo, len: (gemJson.respuesta || '').length }));
  if (!gemJson.geminiActivo) {
    await page.waitForTimeout(3000);
    gemPromise = page.waitForResponse(r => r.url().includes('/api/v1/asistente/consultar'));
    await page.locator('#help-input').fill('¿Qué especialidades atienden en el policlínico?');
    await page.locator('button[type="submit"]', { hasText: 'Enviar' }).click();
    gemRes = await gemPromise;
    expect(gemRes.status()).toBe(200);
    gemJson = await gemRes.json();
    console.log('LIVE_GEMINI_RESULT_2=' + JSON.stringify({ fuente: gemJson.fuente, geminiActivo: gemJson.geminiActivo, len: (gemJson.respuesta || '').length }));
  }
  expect((gemJson.respuesta || '').trim().length).toBeGreaterThan(10);
  if (gemJson.geminiActivo) {
    expect(gemJson.fuente).toBe('Gemini Flash · SIGESMED');
  } else {
    expect(gemJson.fuente).toBe('FAQ SIGESMED');
  }

  // 3. Google Maps iframe real en detalle de cita (/paciente/citas/:id)
  await page.goto('/paciente/disponibilidad');
  await page.locator('.booking-specialty', { hasText: 'Pediatría general' }).click();
  await page.locator('button.booking-continue').click();
  await page.locator('.booking-doctor', { hasText: 'Carmen Rosa Salazar' }).first().click();
  await page.locator('button.booking-continue').click();
  const days = page.locator('.booking-calendar__day:not([disabled]):not(.is-outside)');
  let picked = false;
  for (let i = 0; i < Math.min(await days.count(), 10); i++) {
    await days.nth(i).click();
    await page.locator('button.booking-continue', { hasText: 'Ver horarios disponibles' }).click();
    await page.locator('.booking-loading').waitFor({ state: 'detached' }).catch(() => {});
    if ((await page.locator('.booking-slots .booking-slot').count()) > 0) {
      await page.locator('.booking-slots .booking-slot').first().click();
      await page.locator('button.booking-summary__action', { hasText: 'Confirmar cita' }).click();
      await page.waitForURL(/\/citas\/\d+\/pago/);
      picked = true;
      break;
    }
    await page.locator('button.booking-back', { hasText: 'Cambiar fecha' }).click();
  }
  expect(picked).toBeTruthy();

  await page.goto('/paciente/citas');
  const detalleLink = page.locator('table.sg-table a', { hasText: 'Ver detalle' }).first();
  if ((await detalleLink.count()) > 0) {
    await detalleLink.click();
  } else {
    const idMatch = ((await page.locator('table.sg-table tbody tr').first().textContent()) || '').match(/Cita #(\d+)/);
    await page.goto(`/paciente/citas/${idMatch![1]}`);
  }
  const mapIframe = page.locator('app-clinic-map iframe');
  await expect(mapIframe).toBeVisible();
  expect(await mapIframe.getAttribute('src')).toContain('google.com/maps');

  // 4. Doctor RxNorm real (Paracetamol -> RXCUI NIH/NLM)
  await page.locator('button.sg-logout-btn').click();
  await page.waitForURL(/\/login/);
  await loginDoctor(page);
  await page.goto('/doctor/recetas');
  const rxPromise = page.waitForResponse(r => r.url().includes('/api/v1/medicamentos/rxnorm') && r.url().includes('Paracetamol'));
  await page.locator('#rx-search').fill('Paracetamol');
  await page.locator('button', { hasText: 'Buscar RxNorm' }).click();
  const rxRes = await rxPromise;
  expect(rxRes.status()).toBe(200);
  const rxList = await rxRes.json();
  console.log('LIVE_RXNORM_COUNT=' + rxList.length + ' FIRST_RXCUI=' + (rxList[0]?.rxcui || ''));
  expect(rxList.length).toBeGreaterThan(0);
  await expect(page.locator('.sg-rx-panel .sg-rx-option__badge', { hasText: 'RXCUI #' }).first()).toBeVisible();

  const cspViolations = await page.evaluate(() => (window as any).__sigesmedCspViolations ?? []);
  if (cspViolations.length) console.log('CSP_VIOLATIONS=' + JSON.stringify(cspViolations));
  expect(pageErrors, `Page errors: ${pageErrors.join(' | ')}`).toEqual([]);
  expect(consoleErrors, `Console errors: ${consoleErrors.join(' | ')}`).toEqual([]);
});
