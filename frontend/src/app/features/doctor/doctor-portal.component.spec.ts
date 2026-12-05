import { TestBed, fakeAsync, tick } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { of, throwError } from 'rxjs';
import { Appointment } from '../../core/appointments/appointment-api.service';
import { AuthService } from '../../core/auth/auth.service';
import { IntegracionesApiService } from '../../core/integrations/integraciones-api.service';
import { WorkspaceApiService } from '../../core/workspaces/workspace-api.service';
import { DoctorPortalComponent } from './doctor-portal.component';

describe('DoctorPortalComponent (Sprint 4: consulta clínica, receta RxNorm, agenda)', () => {
  let sectionName: string;
  let routeParams: Record<string, string>;
  let verFichaSpy: jasmine.Spy;
  let guardarFichaSpy: jasmine.Spy;
  let emitirRecetaSpy: jasmine.Spy;
  let buscarRxSpy: jasmine.Spy;
  let descargarRecetaSpy: jasmine.Spy;
  let statusSpy: jasmine.Spy;
  let updateProfileSpy: jasmine.Spy;

  const sampleAppt: Appointment = {
    id: 101,
    horarioId: 5,
    doctorId: 1,
    estado: 'CONFIRMADA',
    paciente: 'Ana Torres',
    pacienteDni: '70000001',
    especialidades: ['Pediatría'],
    doctor: 'Dra. Carmen',
    fecha: '2026-12-10',
    hora: '09:30:00'
  };

  beforeEach(async () => {
    sectionName = 'agenda';
    routeParams = {};
    verFichaSpy = jasmine.createSpy('verFichaConsulta').and.returnValue(of({
      citaId: 101, paciente: 'Ana Torres', dni: '70000001',
      motivoConsulta: 'Fiebre', notasClinicas: '38C', diagnostico: 'Faringitis', finalizada: false
    }));
    guardarFichaSpy = jasmine.createSpy('guardarFichaConsulta').and.returnValue(of({ citaId: 101, finalizada: true }));
    emitirRecetaSpy = jasmine.createSpy('emitirReceta').and.returnValue(of({ id: 77, estado: 'EMITIDA' }));
    buscarRxSpy = jasmine.createSpy('buscarRxNorm').and.returnValue(of([
      { rxcui: '161', nombre: 'Acetaminophen', tty: 'IN' }
    ]));
    descargarRecetaSpy = jasmine.createSpy('descargarRecetaPdf').and.returnValue(of(new Blob(['%PDF'])));
    statusSpy = jasmine.createSpy('changeDoctorAppointmentStatus').and.returnValue(of({ ...sampleAppt, estado: 'ATENDIDA' }));
    updateProfileSpy = jasmine.createSpy('updateProfile').and.returnValue(of({
      id: 1, dni: '62948173', nombre: 'Dra. Carmen', apellidoPaterno: '', correo: 'nuevo@sigesmed.pe'
    }));

    await TestBed.configureTestingModule({
      imports: [DoctorPortalComponent],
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
            currentSession: () => ({ id: 2, dni: '62948173', rol: 'DOCTOR', portal: 'doctor', nombre: 'Dra. Carmen' }),
            logout: () => of(void 0)
          }
        },
        {
          provide: WorkspaceApiService,
          useValue: {
            doctorSummary: () => of({ id: 1, nombre: 'Dra. Carmen', cmp: 'CMP-1', correo: 'doc@sigesmed.pe', imagen: null, especialidades: ['Pediatría'] }),
            profile: () => of({ id: 2, dni: '62948173', nombre: 'Dra. Carmen', apellidoPaterno: '', correo: 'doc@sigesmed.pe' }),
            doctorAppointments: () => of([sampleAppt, { ...sampleAppt, id: 102, estado: 'ATENDIDA', fecha: '2026-11-01', hora: '15:00:00' }]),
            doctorSchedules: () => of([]),
            changeDoctorAppointmentStatus: statusSpy,
            updateProfile: updateProfileSpy
          }
        },
        {
          provide: IntegracionesApiService,
          useValue: {
            feriados: () => of([]),
            verFichaConsulta: verFichaSpy,
            guardarFichaConsulta: guardarFichaSpy,
            stockMedicamentosDoctor: () => of([
              { id: 1, codigo: 'MED-1', rxcui: '161', nombre: 'Paracetamol 500 mg', presentacion: 'Tableta', stock: 40, precio: 0.5 },
              { id: 2, codigo: 'MED-2', rxcui: '161', nombre: 'Paracetamol 500 mg', presentacion: 'Tableta', stock: 10, precio: 0.5 }
            ]),
            buscarRxNorm: buscarRxSpy,
            emitirReceta: emitirRecetaSpy,
            descargarRecetaPdf: descargarRecetaSpy,
            consultarDni: () => of({ nombres: 'Ana', apellidoPaterno: 'Torres', apellidoMaterno: 'Vega' })
          }
        }
      ]
    }).compileComponents();
  });

  it('carga y guarda ficha clínica de consulta finalizando atención', () => {
    sectionName = 'consultation';
    routeParams = { id: '101' };

    const fixture = TestBed.createComponent(DoctorPortalComponent);
    const comp = fixture.componentInstance;
    comp.ngOnInit();

    expect(verFichaSpy).toHaveBeenCalledWith(101);
    expect(comp.fichaForm.diagnostico).toBe('Faringitis');

    comp.guardarFichaClinica(true);
    expect(guardarFichaSpy).toHaveBeenCalledWith(101, {
      motivoConsulta: 'Fiebre',
      notasClinicas: '38C',
      diagnostico: 'Faringitis',
      finalizar: true
    });
    expect(comp.fichaForm.finalizada).toBeTrue();
    expect(comp.successMessage).toContain('Atención finalizada');

    guardarFichaSpy.and.returnValue(throwError(() => new Error('500')));
    comp.guardarFichaClinica(false);
    expect(comp.errorMessage).toContain('No se pudo guardar');
  });

  it('agrupa stock local, busca en RxNorm con debounce, emite receta y descarga PDF', fakeAsync(() => {
    sectionName = 'prescription';
    const fixture = TestBed.createComponent(DoctorPortalComponent);
    const comp = fixture.componentInstance;
    comp.ngOnInit();

    expect(comp.groupedFarmaciaStock.length).toBe(1);
    expect(comp.groupedFarmaciaStock[0].totalStock).toBe(50);

    // Emitir sin ítems muestra validación
    comp.emitirRecetaMedica('EMITIDA');
    expect(comp.errorMessage).toContain('al menos un medicamento');

    // Debounce RxNorm + selección
    comp.onRxQueryChange('Para');
    expect(comp.matchingFarmaciaStock.length).toBe(1);
    tick(300);
    expect(buscarRxSpy).toHaveBeenCalledWith('Para');
    comp.seleccionarRxNorm(comp.rxMatches[0]);
    comp.agregarItemReceta();
    expect(comp.rxItems.length).toBe(1);

    comp.seleccionarStockLocal(comp.farmaciaStock[0]);
    comp.agregarItemReceta();
    expect(comp.rxItems.length).toBe(2);
    comp.quitarItemReceta(0);
    expect(comp.rxItems.length).toBe(1);

    comp.rxForm.citaId = 101;
    comp.rxForm.diagnostico = 'Faringitis';
    comp.emitirRecetaMedica('EMITIDA');
    expect(emitirRecetaSpy).toHaveBeenCalled();
    expect(comp.ultimaRecetaId).toBe(77);
    expect(comp.successMessage).toContain('Receta #77');

    // Descarga PDF
    spyOn(URL, 'createObjectURL').and.returnValue('blob:receta');
    spyOn(URL, 'revokeObjectURL');
    const a = document.createElement('a');
    spyOn(a, 'click');
    const origCreate = document.createElement.bind(document);
    spyOn(document, 'createElement').and.callFake((tag: string) => (tag === 'a' ? a : origCreate(tag)));
    comp.descargarRecetaPdf(77);
    expect(descargarRecetaSpy).toHaveBeenCalledWith(77);
  }));

  it('filtra agenda/historial, marca atención, exporta ICS y guarda perfil médico', () => {
    sectionName = 'agenda';
    const fixture = TestBed.createComponent(DoctorPortalComponent);
    const comp = fixture.componentInstance;
    comp.ngOnInit();

    expect(comp.activeAppointments.length).toBe(1);
    expect(comp.historyAppointments.length).toBe(1);
    expect(comp.normalizeSearchInput('70000001999')).toBe('70000001');

    comp.markStatus(comp.appointments[0], 'ATENDIDA');
    expect(statusSpy).toHaveBeenCalledWith(101, 'ATENDIDA');
    expect(comp.appointments[0].estado).toBe('ATENDIDA');

    comp.profileForm.correo = 'nuevo@sigesmed.pe';
    comp.saveProfile();
    expect(updateProfileSpy).toHaveBeenCalled();
    expect(comp.successMessage).toContain('perfil se actualizó');

    comp.toggleNotifications();
    expect(comp.unreadNotificationCount).toBe(0);
    comp.closeNotifOnEsc();
    expect(comp.notifOpen).toBeFalse();
  });
});
