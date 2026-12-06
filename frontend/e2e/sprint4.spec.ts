import { expect, Page, Response, test } from '@playwright/test';

const ADMIN_PASS = process.env['SIGESMED_RENDER_ADMIN_PASSWORD'] || process.env['SIGESMED_DEV_ADMIN_PASSWORD'] || 'admin123';
const RECEP_PASS = process.env['SIGESMED_RENDER_RECEPCIONISTA_PASSWORD'] || process.env['SIGESMED_DEV_RECEPCIONISTA_PASSWORD'] || 'recep123';
const DOCTOR_PASS = process.env['SIGESMED_RENDER_DOCTOR_PASSWORD'] || process.env['SIGESMED_DEV_DOCTOR_PASSWORD'] || 'doc123';

interface NetworkFailure {
  status: number;
  url: string;
}

function attachGuards(page: Page, expectedAllowedStatuses: number[] = []) {
  const consoleErrors: string[] = [];
  const pageErrors: string[] = [];
  const apiFailures: NetworkFailure[] = [];
  const requestedApiUrls: string[] = [];

  page.on('console', msg => {
    if (msg.type() === 'error') {
      consoleErrors.push(`${msg.location().url || '(sin URL)'}: ${msg.text()}`);
    }
  });
  page.on('pageerror', err => {
    pageErrors.push(String(err));
  });
  page.on('response', (res: Response) => {
    const url = res.url();
    if (url.includes('/api/')) {
      requestedApiUrls.push(`${res.request().method()} ${url}`);
      const status = res.status();
      if (status >= 400 && !expectedAllowedStatuses.includes(status)) {
        apiFailures.push({ status, url: new URL(url).pathname });
      }
    }
  });
  page.on('dialog', dialog => dialog.accept());

  return { consoleErrors, pageErrors, apiFailures, requestedApiUrls };
}

async function ensureSidebarOpen(page: Page) {
  await page.locator('.startup-splash').waitFor({ state: 'detached', timeout: 10_000 }).catch(() => {});
  const sidebar = page.locator('aside.sg-sidebar');
  await sidebar.waitFor({ state: 'attached', timeout: 15_000 });
  const mobileBtn = page.locator('.sg-mobile-menu-btn');
  if (await mobileBtn.isVisible()) {
    const sidebarOpen = await page.locator('aside.sg-sidebar.is-open').count();
    if (sidebarOpen === 0) {
      await mobileBtn.click();
    }
    await expect(sidebar).toHaveClass(/is-open/);
    await expect(sidebar).toBeVisible();
    await page.waitForTimeout(250);
  }
}

async function clickSidebarLink(page: Page, label: string) {
  await ensureSidebarOpen(page);
  const link = page.locator('nav.sg-nav a', { hasText: label }).first();
  await link.scrollIntoViewIfNeeded();
  await expect(link).toBeInViewport();
  await link.click();
}

async function logoutViaUi(page: Page) {
  await ensureSidebarOpen(page);
  await page.locator('button.sg-logout-btn').click();
  await page.waitForURL(/\/login/);
}

async function loginViaUi(page: Page, identificador: string, clave: string, expectedUrlPattern: RegExp) {
  await page.goto('/login');
  await page.locator('#identifier').fill(identificador);
  await page.locator('#password').fill(clave);
  await page.locator('button.sg-auth-submit').click();
  await page.waitForURL(expectedUrlPattern);
}

async function bookAppointmentWithDoctor(page: Page, skipSlots = 0): Promise<string> {
  await page.goto('/paciente/disponibilidad');
  await page.locator('.booking-specialty', { hasText: 'Pediatría general' }).click();
  await page.locator('button.booking-continue').click();
  await page.locator('.booking-doctor', { hasText: 'Carmen Rosa Salazar' }).first().click();
  await page.locator('button.booking-continue').click();

  let pickedDate = '';
  const days = page.locator('.booking-calendar__day:not([disabled]):not(.is-outside)');
  const dayCount = await days.count();
  for (let i = 0; i < Math.min(dayCount, 12); i++) {
    await days.nth(i).click();
    pickedDate = (await page.locator('.booking-calendar__footer strong').textContent()) ?? '';
    await page.locator('button.booking-continue', { hasText: 'Ver horarios disponibles' }).click();
    await page.locator('.booking-loading').waitFor({ state: 'detached' }).catch(() => {});
    const slots = page.locator('.booking-slots .booking-slot');
    const slotCount = await slots.count();
    if (slotCount > skipSlots) {
      await slots.nth(skipSlots).click();
      await page.locator('button.booking-summary__action', { hasText: 'Confirmar cita' }).click();
      await page.waitForURL(/\/citas\/\d+\/pago/);
      await page.locator('a.payment-back').click();
      await page.waitForURL(/\/paciente\/citas/);
      return pickedDate;
    }
    await page.locator('button.booking-back', { hasText: 'Cambiar fecha' }).click();
  }
  throw new Error('No se encontraron horarios disponibles para Pediatría general');
}

function isoDatePlusDays(offsetDays: number): string {
  const d = new Date();
  d.setDate(d.getDate() + offsetDays);
  return d.toISOString().slice(0, 10);
}

test('Flujo completo multi-rol Sprint 4 en navegador real sin errores de consola ni 4xx/5xx', async ({ page }, testInfo) => {
  const guards = attachGuards(page);
  await page.route('**/api/v1/integraciones/dni/**', route => route.fulfill({
    status: 200,
    contentType: 'application/json',
    body: JSON.stringify({ nombres: 'Datos', apellidoPaterno: 'de prueba', apellidoMaterno: 'SIGESMED' })
  }));
  const idx = testInfo.project.name === 'chrome-desktop' ? 1 : testInfo.project.name === 'chrome-mobile' ? 2 : 3;
  const uniqueSuffix = String(Date.now()).slice(-5);
  const patientDni = `7${idx}${uniqueSuffix}0`.slice(0, 8);
  const patientPass = 'ClavePaciente123!';
  const medCode = `MED-E2E-${idx}${uniqueSuffix}`;

  // 1. PACIENTE: Registro -> Login -> Reservar -> Reprogramar -> Cancelar -> Reservar 2da -> Ticket PDF -> Calendario -> Familia (XSS) -> Perfil
  await page.goto('/registro');
  await page.locator('#name').fill(`Fabiana${idx}`);
  await page.locator('#lastName').fill('Quispe');
  await page.locator('#secondLastName').fill('Mendoza');
  await page.locator('#dni').fill(patientDni);
  await page.locator('#birthDate').fill('1996-05-14');
  await page.locator('#celular').fill(`98765432${idx}`);
  await page.locator('#email').fill(`pac.e2e.${idx}.${uniqueSuffix}@sigesmed.test`);
  await page.locator('#newPassword').fill(patientPass);
  await page.locator('button.sg-gender-opt', { hasText: 'Femenino' }).click();
  await page.locator('button.sg-auth-submit').click();
  await page.waitForURL(/\/login\?registrado=1/);

  await loginViaUi(page, patientDni, patientPass, /\/paciente\/citas/);

  // Book Appointment 1 and test Reschedule + Cancel
  await bookAppointmentWithDoctor(page, 0);
  await page.locator('table.sg-table tbody tr').first().waitFor({ state: 'visible' });

  // Ticket PDF check on /paciente/citas
  const ticketPdfPromise = page.waitForResponse(r => r.url().includes('/ticket.pdf'));
  await page.locator('button.sg-banner-action', { hasText: 'Ticket PDF' }).click();
  const ticketRes = await ticketPdfPromise;
  expect(ticketRes.status()).toBe(200);
  expect(ticketRes.headers()['content-type']).toContain('application/pdf');

  // Calendar (.ics & Google Calendar link)
  await expect(page.locator('button.sg-banner-action', { hasText: '.ics' })).toBeVisible();
  const gcalHref = await page.locator('a.sg-banner-action', { hasText: 'Google Calendar' }).getAttribute('href');
  expect(gcalHref).toContain('calendar.google.com');

  // Reprogramar cita 1
  const initHorariosPromise = page.waitForResponse(r => r.url().includes('/horarios'));
  await page.locator('table.sg-table a.sg-action-neutral', { hasText: 'Reprogramar' }).first().click();
  await page.waitForURL(/\/paciente\/citas\/\d+\/modificar/);
  await initHorariosPromise;
  let rescheduled = false;
  for (let offset = 1; offset <= 14; offset++) {
    if (offset > 1) {
      const targetIso = isoDatePlusDays(offset);
      const dispPromise = page.waitForResponse(r => r.url().includes('/horarios') && r.url().includes(`fecha=${targetIso}`));
      await page.locator('#reschedule-date').fill(targetIso);
      await dispPromise;
    }
    const chips = page.locator('.sg-slot-chip');
    const chipCount = await chips.count();
    if (chipCount > 0) {
      await chips.nth(chipCount > 1 ? 1 : 0).click();
      const confirmBtn = page.locator('button.sg-btn-primary', { hasText: 'Confirmar cambio' });
      await expect(confirmBtn).toBeEnabled();
      await confirmBtn.click();
      await expect(page.locator('.alert-success')).toContainText('reprogramó');
      await page.locator('a.sg-btn-outline', { hasText: 'Mis citas' }).click();
      await page.waitForURL(/\/paciente\/citas$/);
      rescheduled = true;
      break;
    }
  }
  expect(rescheduled).toBeTruthy();

  // Cancelar cita 1 (dialog auto-accepted by attachGuards)
  await page.locator('table.sg-table button.sg-action-danger', { hasText: 'Cancelar' }).first().click();
  await expect(page.locator('.alert-success, [role="status"]').first()).toBeVisible();

  // Reserve Appointment 2 (for Receptionist Payment + MP Transaccion + Doctor Clinical Consultation)
  await bookAppointmentWithDoctor(page, 0);
  const aptRow = page.locator('table.sg-table tbody tr').first();
  await aptRow.waitFor({ state: 'visible' });
  const aptCitaText = (await aptRow.textContent()) || '';
  const aptIdMatch = aptCitaText.match(/Cita #(\d+)/);
  expect(aptIdMatch).not.toBeNull();
  const citaId = aptIdMatch![1];

  // Plin registra una transacción pendiente en el backend, sin contactar un proveedor de pago.
  await page.goto(`/citas/${citaId}/pago`);
  await expect(page.locator('#payment-title')).toHaveText('Completa tu pago');
  await page.locator('button.payment-method', { hasText: 'Plin' }).click();
  let walletPostCount = 0;
  page.on('request', request => {
    if (request.method() === 'POST' && new URL(request.url()).pathname.endsWith('/api/v1/pagos/wallet/PLIN')) {
      walletPostCount++;
    }
  });
  const walletResponsePromise = page.waitForResponse(response =>
    response.request().method() === 'POST' && new URL(response.url()).pathname.endsWith('/api/v1/pagos/wallet/PLIN'));
  await page.locator('button.payment-submit', { hasText: 'Registrar pago con Plin' }).dblclick();
  const walletResponse = await walletResponsePromise;
  expect(walletResponse.status()).toBe(200);
  const walletResult = await walletResponse.json();
  expect(walletResult.estado).toBe('PENDIENTE_VERIFICACION');
  expect(walletResult.citaId).toBe(Number(citaId));
  await expect(page.locator('.payment-result')).toBeVisible();
  await expect(page.locator('.payment-result h3')).toHaveText('Tu cita sigue reservada');
  expect(walletPostCount).toBe(1);
  const paymentCopy = await page.locator('.payment-page').evaluate(root => {
    const attrs = [...root.querySelectorAll<HTMLElement>('*')]
      .flatMap(element => [...element.attributes].map(attribute => attribute.value)).join(' ');
    return `${root.textContent ?? ''} ${attrs}`;
  });
  expect(paymentCopy).not.toMatch(/simulad|simulaci[oó]n|demo|demostraci[oó]n|sandbox|fictici|prueba/i);
  await page.goto('/paciente/citas');

  // Familiares + XSS Escaping check + Delete
  await clickSidebarLink(page, 'Mi familia');
  await expect(page).toHaveURL(/\/paciente\/familia/);
  const xssName = `<img src=x onerror=alert(1)> Hijo${idx}`;
  await page.locator('#fam-dni').fill(`790000${idx}1`.slice(0, 8));
  await page.locator('#fam-nom').fill(xssName);
  await page.locator('#fam-ape').fill('Quispe');
  await page.locator('#fam-par').fill('Hijo');
  await page.locator('button[type="submit"]', { hasText: 'Vincular familiar' }).click();
  await expect(page.locator('table.sg-table td', { hasText: xssName })).toBeVisible();
  expect(await page.locator('img[onerror]').count()).toBe(0);
  await page.locator('button.sg-action-danger', { hasText: 'Quitar' }).first().click();
  await expect(page.locator('table.sg-table td', { hasText: xssName })).toHaveCount(0);

  // Historial & Perfil del Paciente
  await clickSidebarLink(page, 'Historial');
  await expect(page).toHaveURL(/\/paciente\/historial/);
  await clickSidebarLink(page, 'Mi perfil');
  await expect(page).toHaveURL(/\/paciente\/perfil/);
  await expect(page.locator('#patient-dni, body')).toContainText(patientDni);

  // 2. RECEPCIONISTA: Login -> Buscar paciente/DNI -> RENIEC -> Pago presencial -> Ticket PDF -> Historial -> Transacciones
  await logoutViaUi(page);
  await loginViaUi(page, '48291637', RECEP_PASS, /\/recepcionista\/citas/);

  await page.locator('#reception-reniec-dni').fill('74829105');
  await page.locator('button', { hasText: 'Consultar RENIEC' }).click();

  await page.locator('#appointment-search').fill(patientDni);
  await page.locator('#appointment-date').fill('');
  await page.locator('button.sg-btn-primary', { hasText: 'Buscar agenda' }).click();

  const recRow = page.locator('table.sg-table tbody tr', { hasText: patientDni }).first();
  await recRow.waitFor({ state: 'visible' });

  // Ticket PDF from Receptionist & Attendance/History view (note: closing future slots before scheduled hour is blocked with 409 by rule)
  const recTicketPromise = page.waitForResponse(r => r.url().includes('/ticket.pdf'));
  await recRow.locator('button.sg-action-soft', { hasText: 'Ticket PDF' }).click();
  const recTicketRes = await recTicketPromise;
  expect(recTicketRes.status()).toBe(200);

  await clickSidebarLink(page, 'Historial total');
  await expect(page).toHaveURL(/\/recepcionista\/historial/);
  await expect(page.locator('table.sg-table')).toContainText(patientDni);

  // Check Transacciones in Recepcionista portal
  await clickSidebarLink(page, 'Pagos');
  await expect(page).toHaveURL(/\/recepcionista\/pagos/);
  const pendingWalletRow = page.locator('table.sg-table tbody tr', { hasText: patientDni }).first();
  await expect(pendingWalletRow).toContainText('PENDIENTE_VERIFICACION');
  const cajaResponsePromise = page.waitForResponse(response =>
    response.request().method() === 'PATCH' && /\/api\/v1\/recepcionista\/transacciones\/\d+\/confirmar$/.test(new URL(response.url()).pathname));
  await pendingWalletRow.locator('button', { hasText: 'Confirmar en caja' }).click();
  const cajaResponse = await cajaResponsePromise;
  if (!cajaResponse.ok()) {
    const errorBody = await cajaResponse.json().catch(() => ({} as Record<string, unknown>));
    console.log(`WALLET_CAJA_ERROR status=${cajaResponse.status()} message=${String(errorBody['message'] ?? errorBody['mensaje'] ?? '').replace(/\d{8,}/g, '[NUMERO]').slice(0, 180)}`);
  }
  await expect(pendingWalletRow).toContainText('APROBADO');
  await expect(page.getByText('Pago verificado. La cita quedó confirmada.')).toBeVisible();

  // 3. ADMINISTRADOR: Médicos -> Horarios -> Recepcionistas -> Farmacia (create+stock) -> Reportes + Excel -> Pagos -> Integraciones
  await logoutViaUi(page);
  guards.requestedApiUrls.length = 0;
  await loginViaUi(page, '74829105', ADMIN_PASS, /\/administrador\//);

  await clickSidebarLink(page, 'Médicos');
  await expect(page).toHaveURL(/\/administrador\/doctores/);
  await page.locator('#admin-doc-search').fill('Carmen Rosa Salazar');
  await expect(page.locator('table.sg-table')).toContainText('Carmen Rosa Salazar');

  await clickSidebarLink(page, 'Horarios');
  await expect(page).toHaveURL(/\/administrador\/horarios/);

  await clickSidebarLink(page, 'Recepcionistas');
  await expect(page).toHaveURL(/\/administrador\/recepcionistas/);

  await clickSidebarLink(page, 'Farmacia');
  await expect(page).toHaveURL(/\/administrador\/farmacia/);
  await page.locator('#med-code').fill(medCode);
  await page.locator('#med-name').fill(`Vitamina C E2E ${idx}`);
  await page.locator('#med-pres').fill('Tableta 500mg');
  await page.locator('#med-stock').fill('5');
  await page.locator('#med-price').fill('2.5');
  await page.locator('button[type="submit"]', { hasText: 'Registrar medicamento' }).click();
  const medRow = page.locator('table.sg-table tbody tr', { hasText: medCode });
  await medRow.waitFor({ state: 'visible' });
  await medRow.locator('button', { hasText: 'Reponer' }).click();
  await expect(medRow).toContainText('15 unid.');

  await clickSidebarLink(page, 'Reportes');
  await expect(page).toHaveURL(/\/administrador\/reportes/);
  await page.locator('button', { hasText: 'Actualizar resumen' }).click();
  const excelPromise = page.waitForResponse(r => r.url().includes('/reportes/citas.xlsx'));
  await page.locator('button', { hasText: 'Exportar Excel' }).click();
  const excelRes = await excelPromise;
  expect(excelRes.status()).toBe(200);
  expect(excelRes.headers()['content-type']).toContain('spreadsheetml.sheet');

  const adminTxPromise = page.waitForResponse(r => r.url().includes('/api/v1/administrador/transacciones'));
  await clickSidebarLink(page, 'Pagos');
  await expect(page).toHaveURL(/\/administrador\/pagos/);
  expect((await adminTxPromise).status()).toBe(200);
  await expect(page.locator('table.sg-table')).toContainText(patientDni);
  expect(guards.requestedApiUrls.some(u => u.includes('/api/v1/administrador/transacciones'))).toBeTruthy();
  expect(guards.requestedApiUrls.some(u => u.includes('/api/v1/recepcionista/transacciones'))).toBeFalsy();

  await clickSidebarLink(page, 'Integraciones');
  await expect(page).toHaveURL(/\/administrador\/integraciones/);
  await page.locator('#admin-reniec-query').fill('74829105');
  await page.locator('button', { hasText: 'Consultar RENIEC' }).click();

  // 4. DOCTOR: Agenda -> Consulta -> Finalizar -> Receta -> Historial -> Perfil
  await logoutViaUi(page);
  await loginViaUi(page, '62948173', DOCTOR_PASS, /\/doctor\/agenda/);

  await page.locator('#doc-agenda-search').fill(patientDni);
  const docRow = page.locator('table.sg-table tbody tr', { hasText: patientDni }).first();
  await docRow.waitFor({ state: 'visible' });
  await docRow.locator('a.sg-action-dark', { hasText: 'Abrir ficha' }).click();
  await expect(page).toHaveURL(new RegExp(`/doctor/consulta/${citaId}`));

  await page.locator('#doc-motivo').fill(`Control pediatrico E2E ${idx}`);
  await page.locator('#doc-diag').fill('Control sano');
  await page.locator('#doc-notas').fill('Paciente en buen estado general.');
  await page.locator('button', { hasText: 'Guardar borrador' }).click();
  await expect(page.locator('.alert-success')).toContainText('Borrador');
  await page.locator('button', { hasText: 'Finalizar atención' }).click();
  await expect(page.locator('.alert-success')).toContainText('finalizada');

  await clickSidebarLink(page, 'Emitir receta');
  await expect(page).toHaveURL(/\/doctor\/recetas/);
  const rxOptionValue = await page.locator('#rx-cita option', { hasText: `#${citaId}` }).first().getAttribute('value');
  expect(rxOptionValue).toBeTruthy();
  await page.locator('#rx-cita').selectOption(rxOptionValue!);
  await page.locator('#rx-diag').fill('Prevencion nutricional');
  await page.locator('#rx-med').fill(`Vitamina C E2E ${idx}`);
  await page.locator('#rx-dosis').fill('1 tableta');
  await page.locator('#rx-frec').fill('Cada 24 horas');
  await page.locator('#rx-dur').fill('10 dias');
  await page.locator('button', { hasText: 'Añadir medicamento' }).click();
  await page.locator('button', { hasText: 'Emitir receta' }).click();
  await expect(page.locator('button', { hasText: 'Descargar PDF + QR' })).toBeVisible();

  await clickSidebarLink(page, 'Historial');
  await expect(page).toHaveURL(/\/doctor\/historial/);
  await expect(page.locator('table.sg-table')).toContainText(patientDni);

  await clickSidebarLink(page, 'Mi perfil');
  await expect(page).toHaveURL(/\/doctor\/perfil/);
  await expect(page.locator('#doc-profile-cmp')).toHaveValue(/DEV-CMP-0001/);

  // Verify Paciente can view and download the new Prescription PDF
  await logoutViaUi(page);
  await loginViaUi(page, patientDni, patientPass, /\/paciente\/citas/);
  await clickSidebarLink(page, 'Historial');
  await expect(page).toHaveURL(/\/paciente\/historial/);
  const recPdfPromise = page.waitForResponse(r => r.url().includes('/api/v1/recetas/') && r.url().includes('/pdf'));
  await page.locator('button', { hasText: 'Descargar PDF + QR' }).first().click();
  const recPdfRes = await recPdfPromise;
  expect(recPdfRes.status()).toBe(200);
  expect(recPdfRes.headers()['content-type']).toContain('application/pdf');

  expect(guards.pageErrors, `Errores de página: ${guards.pageErrors.join(' | ')}`).toEqual([]);
  expect(guards.consoleErrors, `Errores de consola: ${guards.consoleErrors.join(' | ')}; API: ${JSON.stringify(guards.apiFailures)}`).toEqual([]);
  expect(guards.apiFailures, `Respuestas HTTP >=400: ${JSON.stringify(guards.apiFailures)}`).toEqual([]);
});
