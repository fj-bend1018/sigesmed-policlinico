import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { Appointment, AppointmentApiService } from '../../core/appointments/appointment-api.service';
import { AuthService } from '../../core/auth/auth.service';
import { IntegracionesApiService } from '../../core/integrations/integraciones-api.service';
import { WorkspaceApiService } from '../../core/workspaces/workspace-api.service';
import { PatientPortalComponent } from './patient-portal.component';

describe('PatientPortalComponent (Calendario .ics y Google Calendar)', () => {
  const sampleAppointment: Appointment = {
    id: 42,
    horarioId: 10,
    doctorId: 5,
    estado: 'CONFIRMADA',
    paciente: 'Ana Torres',
    especialidades: ['Pediatría general'],
    doctor: 'Dra. Carmen Salazar',
    fecha: '2026-12-10',
    hora: '09:00:00'
  };

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [PatientPortalComponent],
      providers: [
        provideRouter([]),
        {
          provide: ActivatedRoute,
          useValue: {
            snapshot: {
              data: { section: 'appointments' },
              paramMap: convertToParamMap({})
            }
          }
        },
        {
          provide: AuthService,
          useValue: {
            currentSession: () => ({ id: 1, dni: '70000001', rol: 'PACIENTE', portal: 'paciente', nombre: 'Ana Torres' })
          }
        },
        {
          provide: WorkspaceApiService,
          useValue: {
            profile: () => of({ id: 1, dni: '70000001', nombre: 'Ana', apellidoPaterno: 'Torres', correo: 'ana@test.pe' }),
            patientAppointments: () => of([sampleAppointment])
          }
        },
        {
          provide: AppointmentApiService,
          useValue: {}
        },
        {
          provide: IntegracionesApiService,
          useValue: {
            consultarDni: () => of({}),
            misRecetas: () => of([])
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
});
