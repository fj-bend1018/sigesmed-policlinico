import AxeBuilder from '@axe-core/playwright';
import { expect, Page, test } from '@playwright/test';

const ADMIN_PASS = process.env['SIGESMED_RENDER_ADMIN_PASSWORD'] || process.env['SIGESMED_DEV_ADMIN_PASSWORD'] || 'admin123';
const RECEP_PASS = process.env['SIGESMED_RENDER_RECEPCIONISTA_PASSWORD'] || process.env['SIGESMED_DEV_RECEPCIONISTA_PASSWORD'] || 'recep123';
const DOCTOR_PASS = process.env['SIGESMED_RENDER_DOCTOR_PASSWORD'] || process.env['SIGESMED_DEV_DOCTOR_PASSWORD'] || 'doc123';

async function ensureSidebarOpen(page: Page) {
  await page.locator('.startup-splash').waitFor({ state: 'detached', timeout: 6000 }).catch(() => {});
  const mobileBtn = page.locator('.sg-mobile-menu-btn');
  if (await mobileBtn.isVisible()) {
    if ((await page.locator('aside.sg-sidebar.is-open').count()) === 0) {
      await mobileBtn.click();
      await page.locator('aside.sg-sidebar.is-open').waitFor({ state: 'attached', timeout: 5000 }).catch(async () => {
        await mobileBtn.click();
      });
    }
    await expect(page.locator('aside.sg-sidebar.is-open')).toBeVisible();
    await page.waitForTimeout(300);
  }
}

async function loginViaUi(page: Page, identificador: string, clave: string, expectedUrl: RegExp) {
  await page.goto('/login');
  await page.locator('#identifier').fill(identificador);
  await page.locator('#password').fill(clave);
  await page.locator('button.sg-auth-submit').click();
  await page.waitForURL(expectedUrl);
}

async function registerUniquePatient(page: Page, seed: string): Promise<{ dni: string; pass: string }> {
  const dni = `7${seed}`.slice(0, 8);
  const pass = 'Resiliencia123!';
  await page.goto('/registro');
  await page.locator('#name').fill('Valeria');
  await page.locator('#lastName').fill('Paredes');
  await page.locator('#secondLastName').fill('Gomez');
  await page.locator('#dni').fill(dni);
  await page.locator('#birthDate').fill('1996-04-12');
  await page.locator('#celular').fill('987111222');
  await page.locator('#email').fill(`resil.${dni}@sigesmed.test`);
  await page.locator('#newPassword').fill(pass);
  await page.locator('button.sg-gender-opt', { hasText: 'Femenino' }).click();
  await page.locator('button.sg-auth-submit').click();
  await page.waitForURL(/\/login\?registrado=1/);
  return { dni, pass };
}

async function assertNoSeriousA11yViolations(page: Page, screenLabel: string) {
  await page.locator('.startup-splash').waitFor({ state: 'detached', timeout: 6000 }).catch(() => {});
  await page.waitForTimeout(450);
  const results = await new AxeBuilder({ page })
    .withTags(['wcag2a', 'wcag2aa'])
    .exclude('iframe')
    .analyze();
  const blockers = results.violations.filter(v => v.impact === 'critical' || v.impact === 'serious');
  expect(
    blockers,
    `[${screenLabel}] Violaciones axe-core críticas/graves: ${JSON.stringify(blockers.map(b => ({ id: b.id, impact: b.impact, nodes: b.nodes.length })))}`
  ).toEqual([]);
}

test('Resiliencia UI ante caida, 500, timeout, sesion expirada 401, corte de red y doble envio', async ({ page }, testInfo) => {
  const projDigit = testInfo.project.name === 'chrome-desktop' ? '1' : testInfo.project.name === 'chrome-mobile' ? '2' : '3';
  const uniqueSeed = projDigit + String(Date.now()).slice(-6);

  // 1. Backend caído al cargar especialidades en /reservar
  await page.route('**/api/v1/especialidades', route => route.abort('failed'));
  await page.goto('/reservar');
  await expect(page.locator('.alert-danger, .booking-error, [role="alert"]').first()).toBeVisible();
  await page.unroute('**/api/v1/especialidades');

  // 2. Error 500 al iniciar sesión (mensaje limpio sin stacktrace)
  await page.route('**/api/v1/auth/login', route =>
    route.fulfill({ status: 500, contentType: 'application/json', body: JSON.stringify({ message: 'Error interno' }) })
  );
  await page.goto('/login');
  await page.locator('#identifier').fill('74829105');
  await page.locator('#password').fill(ADMIN_PASS);
  await page.locator('button.sg-auth-submit').click();
  await expect(page.locator('.alert-danger')).toContainText(/inconveniente|temporal|Error interno/i);
  await expect(page.locator('.alert-danger')).not.toContainText(/NullPointer|Exception|SELECT/i);
  await page.unroute('**/api/v1/auth/login');

  // 3. Timeout / respuesta lenta en lookup RENIEC durante registro (botón vuelve a habilitarse y UI no se congela)
  await page.route('**/api/v1/integraciones/dni/**', async route => {
    await new Promise(r => setTimeout(r, 700));
    await route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify({ nombres: 'LUIS', apellidoPaterno: 'PAZ', apellidoMaterno: 'ROJAS' }) });
  });
  await page.goto('/registro');
  const slowDniPromise = page.waitForResponse(r => r.url().includes('/api/v1/integraciones/dni/71234567'));
  await page.locator('#dni').fill('71234567');
  await slowDniPromise;
  await expect(page.locator('#name')).toHaveValue('Luis', { timeout: 5000 });
  await page.unroute('**/api/v1/integraciones/dni/**');

  // 4. Pérdida de conexión al enviar formulario (conserva los datos ingresados para reintentar)
  await page.route('**/api/v1/auth/registro', route => route.abort('failed'));
  await page.locator('#name').fill('Andrea');
  await page.locator('#lastName').fill('Solis');
  await page.locator('#birthDate').fill('1995-03-20');
  await page.locator('#celular').fill('987654321');
  await page.locator('#email').fill('andrea.solis@sigesmed.test');
  await page.locator('#newPassword').fill('ClaveSegura#1');
  await page.locator('button.sg-gender-opt', { hasText: 'Femenino' }).click();
  await page.locator('button.sg-auth-submit').click();
  await expect(page.locator('.alert-danger')).toBeVisible();
  await expect(page.locator('#dni')).toHaveValue('71234567');
  await expect(page.locator('#name')).toHaveValue('Andrea');
  await page.unroute('**/api/v1/auth/registro');

  // Registro real + Login para pruebas con sesión activa
  const { dni, pass } = await registerUniquePatient(page, uniqueSeed);
  await loginViaUi(page, dni, pass, /\/paciente\/citas/);

  // También retiene formulario de Familiar si cae la red
  await page.goto('/paciente/familia');
  await page.route('**/api/v1/pacientes/familiares', async route => {
    if (route.request().method() === 'POST') return route.abort('failed');
    return route.continue();
  });
  await page.locator('#fam-dni').fill('76543210');
  await page.locator('#fam-nom').fill('Mateo');
  await page.locator('#fam-ape').fill('Paredes');
  await page.locator('button[type="submit"]', { hasText: 'Vincular familiar' }).click();
  await expect(page.locator('#fam-dni')).toHaveValue('76543210');
  await expect(page.locator('#fam-nom')).toHaveValue('Mateo');
  await page.unroute('**/api/v1/pacientes/familiares');

  // 5. Doble envío bloqueado en Reserva de cita (solo 1 POST /api/v1/citas y botón deshabilitado)
  await page.goto('/paciente/disponibilidad');
  await page.locator('.booking-specialty', { hasText: 'Pediatría general' }).click();
  await page.locator('button.booking-continue').click();
  await page.locator('.booking-doctor', { hasText: 'Carmen Rosa Salazar' }).first().click();
  await page.locator('button.booking-continue').click();
  const days = page.locator('.booking-calendar__day:not([disabled]):not(.is-outside)');
  let slotSelected = false;
  for (let i = 0; i < Math.min(await days.count(), 10); i++) {
    await days.nth(i).click();
    await page.locator('button.booking-continue', { hasText: 'Ver horarios disponibles' }).click();
    await page.locator('.booking-loading').waitFor({ state: 'detached' }).catch(() => {});
    if ((await page.locator('.booking-slots .booking-slot').count()) > 0) {
      await page.locator('.booking-slots .booking-slot').first().click();
      slotSelected = true;
      break;
    }
    await page.locator('button.booking-back', { hasText: 'Cambiar fecha' }).click();
  }
  expect(slotSelected).toBeTruthy();

  let citaPostCount = 0;
  await page.route('**/api/v1/citas', async route => {
    if (route.request().method() === 'POST') {
      citaPostCount++;
      await new Promise(r => setTimeout(r, 500));
    }
    await route.continue();
  });
  const confirmBookingBtn = page.locator('button.booking-summary__action', { hasText: 'Confirmar cita' });
  await confirmBookingBtn.dblclick();
  await page.waitForURL(/\/citas\/\d+\/pago/);
  expect(citaPostCount).toBe(1);
  await page.unroute('**/api/v1/citas');

  // El registro de Plin bloquea doble envío y deja la cita reservada para validación de caja.
  await page.locator('button.payment-method', { hasText: 'Plin' }).click();
  let walletPostCount = 0;
  await page.route('**/api/v1/pagos/wallet/PLIN', async route => {
    if (route.request().method() === 'POST') walletPostCount++;
    await new Promise(r => setTimeout(r, 500));
    await route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify({
      estado: 'PENDIENTE_VERIFICACION', paymentId: null, citaId: 1, monto: 40,
      mensaje: 'Pago registrado. Recepción verificará tu pago y confirmará tu cita.'
    }) });
  });
  await page.locator('button.payment-submit', { hasText: 'Registrar pago con Plin' }).dblclick();
  await expect(page.locator('.payment-result h3')).toHaveText('Tu cita sigue reservada');
  expect(walletPostCount).toBe(1);
  await page.unroute('**/api/v1/pagos/wallet/PLIN');

  // 6. Doble envío bloqueado en Emitir receta del Doctor (solo 1 POST /api/v1/doctor/recetas)
  await page.goto('/paciente/citas');
  const citaText = (await page.locator('table.sg-table tbody tr').first().textContent()) || '';
  const citaId = citaText.match(/Cita #(\d+)/)?.[1];
  expect(citaId).toBeTruthy();

  await ensureSidebarOpen(page);
  await page.locator('button.sg-logout-btn').click();
  await page.waitForURL(/\/login/);

  await loginViaUi(page, '62948173', DOCTOR_PASS, /\/doctor\/agenda/);
  await page.goto('/doctor/recetas');
  await page.locator('#rx-cita').selectOption(await page.locator('#rx-cita option', { hasText: `#${citaId}` }).first().getAttribute('value') || '0');
  await page.locator('#rx-diag').fill('Control');
  await page.locator('#rx-med').fill('Paracetamol 500 mg');
  await page.locator('button', { hasText: 'Añadir medicamento' }).click();

  let rxPostCount = 0;
  await page.route('**/api/v1/doctor/recetas', async route => {
    if (route.request().method() === 'POST') {
      rxPostCount++;
      await new Promise(r => setTimeout(r, 500));
    }
    await route.continue();
  });
  const emitRxBtn = page.locator('button.sg-btn-primary', { hasText: 'Emitir receta' });
  await emitRxBtn.dblclick();
  await expect(page.locator('button', { hasText: 'Descargar PDF + QR' })).toBeVisible();
  expect(rxPostCount).toBe(1);
  await page.unroute('**/api/v1/doctor/recetas');

  // 7. Sesión expirada (401 en ruta protegida redirige a /login)
  await page.route('**/api/v1/doctor/resumen', route =>
    route.fulfill({ status: 401, contentType: 'application/json', body: JSON.stringify({ message: 'No autenticado' }) })
  );
  await page.goto('/doctor/perfil');
  await page.waitForURL(/\/login/);
  await page.unroute('**/api/v1/doctor/resumen');
});

test('Accesibilidad WCAG 2A/2AA (axe-core), teclado y responsive 375px / 768px / 1280px', async ({ page }, testInfo) => {
  const projDigit = testInfo.project.name === 'chrome-desktop' ? '4' : testInfo.project.name === 'chrome-mobile' ? '5' : '6';
  const uniqueSeed = projDigit + String(Date.now()).slice(-6);
  const { dni, pass } = await registerUniquePatient(page, uniqueSeed);

  // Vistas públicas + Login con teclado (Tab/Enter)
  await page.goto('/login');
  await assertNoSeriousA11yViolations(page, '/login');
  await page.locator('#identifier').focus();
  await page.keyboard.type(dni);
  for (let i = 0; i < 4; i++) {
    await page.keyboard.press('Tab');
    if ((await page.evaluate(() => document.activeElement?.id)) === 'password') break;
  }
  await expect(page.locator('#password')).toBeFocused();
  await page.keyboard.type(pass);
  await page.keyboard.press('Enter');
  await page.waitForURL(/\/paciente\/citas/);

  // Pantallas Paciente (a11y + teclado en reserva)
  for (const route of ['/paciente/citas', '/paciente/familia', '/paciente/ayuda', '/paciente/historial', '/paciente/disponibilidad']) {
    await page.goto(route);
    await expect(page.locator('h1, h2').first()).toBeVisible();
    await assertNoSeriousA11yViolations(page, route);
  }
  await page.locator('.booking-specialty').first().focus();
  await page.keyboard.press('Enter');

  // Pantallas Recepcionista (a11y)
  await page.goto('/paciente/citas');
  await ensureSidebarOpen(page);
  await page.locator('button.sg-logout-btn').click();
  await page.waitForURL(/\/login/);
  await loginViaUi(page, '48291637', RECEP_PASS, /\/recepcionista\/citas/);
  for (const route of ['/recepcionista/citas', '/recepcionista/pagos']) {
    await page.goto(route);
    await expect(page.locator('h1, h2').first()).toBeVisible();
    await assertNoSeriousA11yViolations(page, route);
  }

  // Pantallas Administrador (a11y)
  await ensureSidebarOpen(page);
  await page.locator('button.sg-logout-btn').click();
  await page.waitForURL(/\/login/);
  await loginViaUi(page, '74829105', ADMIN_PASS, /\/administrador\//);
  for (const route of ['/administrador/doctores', '/administrador/farmacia', '/administrador/reportes', '/administrador/pagos', '/administrador/integraciones']) {
    await page.goto(route);
    await expect(page.locator('h1, h2').first()).toBeVisible();
    await assertNoSeriousA11yViolations(page, route);
  }

  // Pantallas Doctor (a11y + teclado en receta)
  await ensureSidebarOpen(page);
  await page.locator('button.sg-logout-btn').click();
  await page.waitForURL(/\/login/);
  await loginViaUi(page, '62948173', DOCTOR_PASS, /\/doctor\/agenda/);
  for (const route of ['/doctor/agenda', '/doctor/recetas']) {
    await page.goto(route);
    await expect(page.locator('h1, h2').first()).toBeVisible();
    await assertNoSeriousA11yViolations(page, route);
  }
  await page.locator('#rx-search').focus();
  await page.keyboard.type('Ibu');
  await page.keyboard.press('Enter');

  // Responsive check en 375px, 768px, 1280px sin desbordamiento horizontal
  const viewports = [
    { width: 375, height: 812 },
    { width: 768, height: 1024 },
    { width: 1280, height: 800 },
  ];
  for (const vp of viewports) {
    await page.setViewportSize(vp);
    for (const r of ['/doctor/agenda', '/doctor/recetas']) {
      await page.goto(r);
      await expect(page.locator('h1, h2').first()).toBeVisible();
      const overflow = await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth);
      expect(overflow, `Overflow horizontal en ${r} (${vp.width}px): ${overflow}px`).toBeLessThanOrEqual(1);
    }
  }
  await page.goto('/');
  for (const vp of viewports) {
    await page.setViewportSize(vp);
    const overflow = await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth);
    expect(overflow, `Overflow horizontal en / (${vp.width}px): ${overflow}px`).toBeLessThanOrEqual(1);
  }
});
