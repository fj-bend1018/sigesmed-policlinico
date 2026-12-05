import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { of, throwError } from 'rxjs';
import { Appointment, AppointmentApiService } from '../../core/appointments/appointment-api.service';
import { AuthService } from '../../core/auth/auth.service';
import { IntegracionesApiService } from '../../core/integrations/integraciones-api.service';
import { WorkspaceApiService } from '../../core/workspaces/workspace-api.service';
import { PatientPortalComponent } from './patient-portal.component';

describe('PatientPortalComponent (Calendario .ics, Google Calendar y módulos Sprint 4)', () => {
  let sectionName: string;
  let routeParams: Record<string, string>;
  let listarFamSpy: jasmine.Spy;
  let agregarFamSpy: jasmine.Spy;
  let eliminarFamSpy: jasmine.Spy;
  let misRecetasSpy: jasmine.Spy;
  let ticketPdfSpy: jasmine.Spy;
  let recetaPdfSpy: jasmine.Spy;
  let asistenteSpy: jasmine.Spy;
  let cancelSpy: jasmine.Spy;
  let rescheduleSpy: jasmine.Spy;
  let updateProfileSpy: jasmine.Spy;

  const sampleAppointment: Appointment = {
    id: 42,
    horarioId: 10,
    doctorId: 5,
    estado: 'RESERVADA',
    paciente: 'Ana Torres',
    especialidades: ['Pediatría general'],
    doctor: 'Dra. Carmen Salazar',
    fecha: '2026-12-10',
    hora: '09:00:00'
  };

  beforeEach(async () => {
    sectionName = 'appointments';
    routeParams = {};
    listarFamSpy = jasmine.createSpy('listarFamiliares').and.returnValue(of([
      { id: 7, dni: '71234567', nombres: 'Mateo', apellidos: 'Quispe', parentesco: 'Hijo' }
    ]));
    agregarFamSpy = jasmine.createSpy('agregarFamiliar').and.returnValue(of({ id: 8 }));
    eliminarFamSpy = jasmine.createSpy('eliminarFamiliar').and.returnValue(of({ ok: true }));
    misRecetasSpy = jasmine.createSpy('misRecetas').and.returnValue(of([
      { id: 55, citaId: 42, doctor: 'Dra. Carmen Salazar', diagnostico: 'Control', fecha: '2026-12-10', items: [] }
    ]));
    ticketPdfSpy = jasmine.createSpy('descargarTicketPdf').and.returnValue(of(new Blob(['%PDF'])));
    recetaPdfSpy = jasmine.createSpy('descargarRecetaPdf').and.returnValue(of(new Blob(['%PDF'])));
    asistenteSpy = jasmine.createSpy('consultarAsistente').and.returnValue(of({
      respuesta: 'Atendemos de **Lunes a Sábado**', fuente: 'Gemini Flash · SIGESMED', geminiActivo: true
    }));
    cancelSpy = jasmine.createSpy('cancelMyAppointment').and.returnValue(of(void 0));
    rescheduleSpy = jasmine.createSpy('rescheduleMyAppointment').and.returnValue(of(void 0));
    updateProfileSpy = jasmine.createSpy('updateProfile').and.returnValue(of({
      id: 1, dni: '70000001', nombre: 'Ana', apellidoPaterno: 'Torres', correo: 'ana2@test.pe', celular: '987654321', direccion: 'Ate'
    }));

    await TestBed.configureTestingModule({
      imports: [PatientPortalComponent],
      providers: [
        provideRouter([]),
        {
          provide: ActivatedRoute,
          useValue: {
            get snapshot() {
              return {
                data: { section: sectionName },
                paramMap: convertToParamMap(routeParams)
              };
            }
          }
        },
        {
          provide: AuthService,
          useValue: {
            currentSession: () => ({ id: 1, dni: '70000001', rol: 'PACIENTE', portal: 'paciente', nombre: 'Ana Torres' }),
            logout: () => of(void 0)
          }
        },
        {
          provide: WorkspaceApiService,
          useValue: {
            profile: () => of({ id: 1, dni: '70000001', nombre: 'Ana', apellidoPaterno: 'Torres', correo: 'ana@test.pe', celular: '987654321', direccion: 'Ate' }),
            patientAppointments: () => of([sampleAppointment]),
            myAppointments: () => of([sampleAppointment]),
            cancelMyAppointment: cancelSpy,
            rescheduleMyAppointment: rescheduleSpy,
            updateProfile: updateProfileSpy
          }
        },
        {
          provide: AppointmentApiService,
          useValue: {
            appointment: () => of(sampleAppointment),
            slots: () => of([{ id: 99, doctorId: 5, doctor: 'Dra. Carmen', especialidadId: 1, especialidad: 'Pediatría', fecha: '2027-01-10', hora: '10:00:00' }]),
            serviceSlots: () => of([])
          }
        },
        {
          provide: IntegracionesApiService,
          useValue: {
            consultarDni: () => of({}),
            misRecetas: misRecetasSpy,
            listarFamiliares: listarFamSpy,
            agregarFamiliar: agregarFamSpy,
            eliminarFamiliar: eliminarFamSpy,
            descargarTicketPdf: ticketPdfSpy,
            descargarRecetaPdf: recetaPdfSpy,
            consultarAsistente: asistenteSpy
          }
        }
      ]
    }).compileComponents();
  });

  it('genera enlace válido de Google Calendar con horario Lima (+30 min) y datos de la cita', () => {
    const fixture = TestBed.createComponent(PatientPortalComponent);
    const comp = fixture.componentInstance;

    const urlStr = comp.googleCalendarUrl(sampleAppointment);
    const parsed = new URL(urlStr);

    expect(parsed.origin + parsed.pathname).toBe('https://calendar.google.com/calendar/render');
    expect(parsed.searchParams.get('action')).toBe('TEMPLATE');
    expect(parsed.searchParams.get('ctz')).toBe('America/Lima');
    expect(parsed.searchParams.get('dates')).toBe('20261210T090000/20261210T093000');
    expect(parsed.searchParams.get('text')).toContain('Pediatría general');
    expect(parsed.searchParams.get('details')).toContain('Cita #42 con Dra. Carmen Salazar');
    expect(parsed.searchParams.get('location')).toContain('San Gregorio, Ate, Lima');
  });

  it('descarga archivo .ics válido con VCALENDAR, DTSTART/DTEND y alarma VALARM', async () => {
    const fixture = TestBed.createComponent(PatientPortalComponent);
    const comp = fixture.componentInstance;

    let capturedBlob: Blob | null = null;
    spyOn(URL, 'createObjectURL').and.callFake((obj: Blob | MediaSource) => {
      capturedBlob = obj as Blob;
      return 'blob:sigesmed-ics-test';
    });
    const revokeSpy = spyOn(URL, 'revokeObjectURL').and.stub();

    const anchorMock = document.createElement('a');
    const clickSpy = spyOn(anchorMock, 'click').and.stub();
    const originalCreate = document.createElement.bind(document);
    spyOn(document, 'createElement').and.callFake((tagName: string) =>
      tagName === 'a' ? anchorMock : originalCreate(tagName)
    );

    comp.downloadIcs(sampleAppointment);

    expect(capturedBlob).not.toBeNull();
    expect(capturedBlob!.type).toBe('text/calendar;charset=utf-8');
    expect(anchorMock.download).toBe('cita-42-sigesmed.ics');
    expect(anchorMock.href).toContain('blob:sigesmed-ics-test');
    expect(clickSpy).toHaveBeenCalledTimes(1);
    expect(revokeSpy).toHaveBeenCalledWith('blob:sigesmed-ics-test');

    const icsText = await capturedBlob!.text();
    expect(icsText).toContain('BEGIN:VCALENDAR');
    expect(icsText).toContain('VERSION:2.0');
    expect(icsText).toContain('UID:sigesmed-cita-42@policlinico.pe');
    expect(icsText).toContain('DTSTART;TZID=America/Lima:20261210T090000');
    expect(icsText).toContain('DTEND;TZID=America/Lima:20261210T093000');
    expect(icsText).toContain('SUMMARY:Pediatría general - Policlínico Infantil');
    expect(icsText).toContain('BEGIN:VALARM');
    expect(icsText).toContain('TRIGGER:-PT60M');
    expect(icsText).toContain('END:VCALENDAR');
  });

  it('gestiona familiares, recetas en historial, PDF y asistente IA con respaldo', () => {
    sectionName = 'family';
    const famFixture = TestBed.createComponent(PatientPortalComponent);
    const famComp = famFixture.componentInstance;
    famComp.ngOnInit();
    expect(listarFamSpy).toHaveBeenCalled();
    expect(famComp.familiares.length).toBe(1);

    famComp.familiarForm = { dni: '123', nombres: '', apellidos: '', parentesco: '' };
    famComp.addFamilyMember();
    expect(famComp.errorMessage).toContain('DNI de 8 dígitos');

    famComp.familiarForm = { dni: '76543210', nombres: 'Lucia', apellidos: 'Torres', parentesco: 'Hija' };
    famComp.addFamilyMember();
    expect(agregarFamSpy).toHaveBeenCalledWith({ dni: '76543210', nombres: 'Lucia', apellidos: 'Torres', parentesco: 'Hija' });
    expect(famComp.successMessage).toContain('Familiar vinculado');

    famComp.removeFamilyMember(7);
    expect(eliminarFamSpy).toHaveBeenCalledWith(7);

    // Historial + recetas + PDFs
    sectionName = 'history';
    const histFixture = TestBed.createComponent(PatientPortalComponent);
    const histComp = histFixture.componentInstance;
    histComp.ngOnInit();
    expect(misRecetasSpy).toHaveBeenCalled();
    expect(histComp.recetas.length).toBe(1);

    spyOn(URL, 'createObjectURL').and.returnValue('blob:pdf');
    spyOn(URL, 'revokeObjectURL');
    const a = document.createElement('a');
    spyOn(a, 'click');
    const origCreate = document.createElement.bind(document);
    spyOn(document, 'createElement').and.callFake((tag: string) => (tag === 'a' ? a : origCreate(tag)));

    histComp.downloadTicketPdf(42);
    expect(ticketPdfSpy).toHaveBeenCalledWith(42);
    histComp.downloadRecetaPdf(55);
    expect(recetaPdfSpy).toHaveBeenCalledWith(55);

    // Ayuda + Gemini + fallback ante error HTTP
    sectionName = 'help';
    const helpFixture = TestBed.createComponent(PatientPortalComponent);
    const helpComp = helpFixture.componentInstance;
    helpComp.askFaq('ubicacion');
    helpComp.helpInput = '¿Horario?';
    helpComp.sendHelpMessage();
    expect(asistenteSpy).toHaveBeenCalledWith('¿Horario?');
    expect(helpComp.helpMessages[helpComp.helpMessages.length - 1].text).toBe('Atendemos de Lunes a Sábado');

    asistenteSpy.and.returnValue(throwError(() => new Error('503')));
    helpComp.helpInput = 'Otro tema';
    helpComp.sendHelpMessage();
    expect(helpComp.helpMessages[helpComp.helpMessages.length - 1].source).toBe('FAQ SIGESMED');
  });

  it('valida perfil, cancela y reprograma cita correctamente', () => {
    sectionName = 'editProfile';
    const profFixture = TestBed.createComponent(PatientPortalComponent);
    const profComp = profFixture.componentInstance;
    profComp.ngOnInit();
    profComp.profileForm = { correo: 'invalido', celular: '987654321', direccion: 'Ate' };
    profComp.saveProfile();
    expect(profComp.errorMessage).toContain('correo válido');

    profComp.profileForm = { correo: 'ana2@test.pe', celular: '987654321', direccion: 'Ate' };
    profComp.saveProfile();
    expect(updateProfileSpy).toHaveBeenCalled();
    expect(profComp.successMessage).toContain('actualizaron');

    spyOn(window, 'confirm').and.returnValue(true);
    profComp.cancelAppointment(sampleAppointment);
    expect(cancelSpy).toHaveBeenCalledWith(42, '');

    sectionName = 'reschedule';
    routeParams = { id: '42' };
    const resFixture = TestBed.createComponent(PatientPortalComponent);
    const resComp = resFixture.componentInstance;
    resComp.ngOnInit();
    expect(resComp.slots.length).toBe(1);
    resComp.selectedSlotId = '99';
    rescheduleSpy.and.returnValue(of(void 0));
    resComp.reschedule();
    expect(rescheduleSpy).toHaveBeenCalledWith(42, 99);
    expect(resComp.successMessage).toContain('reprogramó');

    // Detail (válido e inválido), paginación, filtros, notificaciones, celulares y messageFrom
    sectionName = 'detail';
    routeParams = { id: 'abc' };
    const badDet = TestBed.createComponent(PatientPortalComponent);
    badDet.componentInstance.ngOnInit();
    expect(badDet.componentInstance.errorMessage).toContain('no es válida');

    routeParams = { id: '42' };
    const det = TestBed.createComponent(PatientPortalComponent).componentInstance;
    det.ngOnInit();
    expect(det.appointment?.id).toBe(42);
    expect(det.clinicMapsUrl()).toContain('google.com/maps');
    expect(det.statusLabel('NO_ASISTIO')).toContain('No asistió');
    expect(det.normalizeCellularInput('987-654-321999')).toBe('987654321');
    expect(det.isInvalidCellular('123')).toBeTrue();

    det.appointments = [sampleAppointment, { ...sampleAppointment, id: 43, fecha: '2026-12-25', doctor: 'Dr. Perez' }];
    det.historyQuery = 'Carmen';
    expect(det.filteredAppointments.length).toBe(1);
    det.historyQuery = '';
    det.setPage(1, );
    expect(det.pagedAppointments.length).toBe(2);

    det.toggleNotifications();
    expect(det.unreadNotificationCount).toBe(0);
    det.markNotificationRead('patient-expired-info');
    det.closeNotifOnEsc();
    expect(det.notifOpen).toBeFalse();

    det.resetToAutoAvatar();
    expect(det.successMessage).toContain('restauró tu avatar');
    const msgFn = (det as unknown as { messageFrom(e: unknown, f: string): string }).messageFrom.bind(det);
    expect(msgFn({ status: 0 }, 'x')).toContain('No se pudo conectar');
    expect(msgFn({ status: 401 }, 'x')).toContain('sesión ha expirado');
    expect(msgFn({ status: 403 }, 'x')).toContain('Acceso denegado');
    expect(msgFn({ status: 409 }, 'x')).toContain('conflicto');
    det.logout();
  });

  it('muestra enlace directo a /citas/:id/pago solo cuando la cita está RESERVADA', () => {
    sectionName = 'appointments';
    const fixture = TestBed.createComponent(PatientPortalComponent);
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    const payLinksReservada = Array.from(el.querySelectorAll('a'))
      .filter(a => a.getAttribute('href')?.includes('/citas/42/pago'));
    expect(payLinksReservada.length).toBeGreaterThanOrEqual(2);

    fixture.componentInstance.appointments = [{ ...sampleAppointment, estado: 'CONFIRMADA' }];
    fixture.detectChanges();
    const payLinksConfirmada = Array.from(el.querySelectorAll('a'))
      .filter(a => a.getAttribute('href')?.includes('/citas/42/pago'));
    expect(payLinksConfirmada.length).toBe(0);
  });
});
