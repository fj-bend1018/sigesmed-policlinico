import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { AuthService } from '../../core/auth/auth.service';
import { AppointmentApiService } from '../../core/appointments/appointment-api.service';
import { IntegracionesApiService } from '../../core/integrations/integraciones-api.service';
import { WorkspaceApiService } from '../../core/workspaces/workspace-api.service';
import { RolePortalComponent } from './role-portal.component';

describe('RolePortalComponent (CN-BUS-003)', () => {
  let receptionSpy: jasmine.Spy;
  let recurringSpy: jasmine.Spy;
  let schedulesSpy: jasmine.Spy;
  let txRecepSpy: jasmine.Spy;
  let txAdminSpy: jasmine.Spy;
  let crearMedSpy: jasmine.Spy;
  let actualizarMedSpy: jasmine.Spy;
  let rxAdminSpy: jasmine.Spy;
  let resumenRepSpy: jasmine.Spy;
  let excelRepSpy: jasmine.Spy;
  let verifMpSpy: jasmine.Spy;
  let estadoIntSpy: jasmine.Spy;
  let sessionRole = 'RECEPCIONISTA';
  let sectionName = 'appointments';
  let routeParamsRef: Record<string, string> = {};

  beforeEach(async () => {
    sessionRole = 'RECEPCIONISTA';
    sectionName = 'appointments';
    routeParamsRef = {};
    receptionSpy = jasmine.createSpy('receptionAppointments').and.returnValue(of([]));
    recurringSpy = jasmine.createSpy('createRecurringSchedules').and.returnValue(of({
      doctorId: 1,
      doctor: 'Dr. Demo',
      creados: 8,
      horarios: []
    }));
    schedulesSpy = jasmine.createSpy('schedules').and.returnValue(of([]));
    txRecepSpy = jasmine.createSpy('listarTransacciones').and.returnValue(of([]));
    txAdminSpy = jasmine.createSpy('listarTransaccionesAdmin').and.returnValue(of([]));
    crearMedSpy = jasmine.createSpy('crearMedicamentoAdmin').and.returnValue(of({ id: 10 }));
    actualizarMedSpy = jasmine.createSpy('actualizarMedicamentoAdmin').and.returnValue(of({ id: 1 }));
    rxAdminSpy = jasmine.createSpy('buscarRxNorm').and.returnValue(of([{ rxcui: '161', nombre: 'Acetaminophen', tty: 'IN' }]));
    resumenRepSpy = jasmine.createSpy('resumenReportesAdmin').and.returnValue(of({ total: 12, atendidas: 8, ausencias: 2, servicios: 3 }));
    excelRepSpy = jasmine.createSpy('descargarReporteExcel').and.returnValue(of(new Blob(['PK'])));
    verifMpSpy = jasmine.createSpy('verificarPagoMp').and.returnValue(of({ paymentId: 'PAY-1', estado: 'APROBADO', citaId: 10, detalle: 'ok' }));
    estadoIntSpy = jasmine.createSpy('estadoIntegracionesAdmin').and.returnValue(of([{ nombre: 'RENIEC', categoria: 'Identidad', activo: true, detalle: 'OK' }]));

    await TestBed.configureTestingModule({
      imports: [RolePortalComponent],
      providers: [
        provideRouter([]),
        {
          provide: ActivatedRoute,
          useValue: {
            get snapshot() {
              return {
                data: { role: sessionRole, section: sectionName },
                paramMap: convertToParamMap(routeParamsRef)
              };
            }
          }
        },
        {
          provide: WorkspaceApiService,
          useValue: {
            receptionAppointments: receptionSpy,
            receptionAppointment: () => of({ id: 10, horarioId: 5, doctorId: 1, estado: 'RESERVADA', paciente: 'Ana', especialidades: ['Pediatría'], doctor: 'Dra. Carmen', fecha: '2026-12-10', hora: '09:00:00' }),
            cancelReceptionAppointment: () => of(void 0),
            changeAppointmentState: () => of(void 0),
            registerReceptionPayment: () => of({ pagoId: 1, citaId: 10, codigoComprobante: 'CMP-PAGO-000001', metodo: 'EFECTIVO', monto: 80, estadoPago: 'PAGADO', estadoCita: 'CONFIRMADA', paciente: 'Ana', pacienteDni: '70000001', atencion: 'Pediatría', doctor: 'Dra. Carmen', fecha: '2026-12-10', hora: '09:00:00', registradoPorDni: '48291637' }),
            rescheduleReceptionAppointment: () => of(void 0),
            createRecurringSchedules: recurringSpy,
            schedules: schedulesSpy,
            schedule: () => of({ id: 5, doctorId: 1, servicioId: null, doctor: 'Dr. Demo', servicio: null, especialidad: 'Pediatría', fecha: '2027-01-10', hora: '09:00:00', disponible: true, estado: 'DISPONIBLE' }),
            createSchedule: () => of({ id: 6 }),
            updateSchedule: () => of({ id: 5 }),
            deleteSchedule: () => of(void 0),
            doctors: () => of([{ id: 1, nombre: 'Dr. Demo', cmp: 'DEV-CMP-1', estado: 'ACTIVO', especialidades: ['Pediatría'], especialidadIds: [1] }]),
            doctor: () => of({ id: 1, nombre: 'Dr. Demo', cmp: 'DEV-CMP-1', estado: 'ACTIVO', especialidades: ['Pediatría'], especialidadIds: [1] }),
            createDoctor: () => of({ id: 2 }),
            updateDoctor: () => of({ id: 1 }),
            setDoctorState: () => of({ id: 1, estado: 'INACTIVO' }),
            receptionists: () => of([{ id: 1, nombre: 'Rosa', apellidoPaterno: 'Diaz', dni: '48291637', correo: 'r@s.pe', estado: 'ACTIVO' }]),
            receptionist: () => of({ id: 1, nombre: 'Rosa', apellidoPaterno: 'Diaz', dni: '48291637', correo: 'r@s.pe', estado: 'ACTIVO' }),
            createReceptionist: () => of({ id: 2 }),
            updateReceptionist: () => of({ id: 1 }),
            setReceptionistState: () => of({ id: 1, estado: 'INACTIVO' }),
            profile: () => of({ id: 1, dni: '74829105', nombre: 'Admin', apellidoPaterno: 'Sigesmed', correo: 'adm@s.pe', celular: '987654321', direccion: 'Ate' }),
            updateProfile: () => of({ id: 1, dni: '74829105', nombre: 'Admin', apellidoPaterno: 'Sigesmed', correo: 'adm2@s.pe', celular: '987654321', direccion: 'Ate' })
          }
        },
        {
          provide: AppointmentApiService,
          useValue: {
            specialties: () => of([{ id: 1, nombre: 'Pediatría' }]),
            complementaryServices: () => of([{ id: 1, nombre: 'Laboratorio' }]),
            slots: () => of([{ id: 9, doctorId: 1, doctor: 'Dr. Demo', especialidadId: 1, especialidad: 'Pediatría', fecha: '2027-01-12', hora: '10:00:00' }]),
            serviceSlots: () => of([])
          }
        },
        {
          provide: AuthService,
          useValue: {
            currentSession: () => ({ rol: sessionRole, role: sessionRole, identifier: '48291637' }),
            logout: () => of(void 0)
          }
        },
        {
          provide: IntegracionesApiService,
          useValue: {
            feriados: () => of([]),
            estadoIntegracionesAdmin: estadoIntSpy,
            listarMedicamentosAdmin: () => of([
              { id: 1, codigo: 'MED-1', rxcui: '723', nombre: 'Amoxicilina', presentacion: 'Cápsula', stock: 10, precio: 1.5, estado: 'STOCK_BAJO' }
            ]),
            recetasRecientesAdmin: () => of([{ id: 1, paciente: 'Ana', doctor: 'Dra. Carmen', estado: 'EMITIDA', fecha: '2026-12-10' }]),
            crearMedicamentoAdmin: crearMedSpy,
            actualizarMedicamentoAdmin: actualizarMedSpy,
            buscarRxNorm: rxAdminSpy,
            listarTransacciones: txRecepSpy,
            listarTransaccionesAdmin: txAdminSpy,
            verificarPagoMp: verifMpSpy,
            confirmarPagoWallet: () => of({ id: 1 }),
            descargarTicketPdf: () => of(new Blob(['%PDF'])),
            consultarDni: () => of({ nombres: 'Rosa', apellidoPaterno: 'Diaz', apellidoMaterno: 'Paz' }),
            resumenReportesAdmin: resumenRepSpy,
            descargarReporteExcel: excelRepSpy
          }
        }
      ]
    }).compileComponents();
  });

  it('rejects invalid DNIs (7000001, 7000A001) without calling API and allows valid DNI, name, and email with digits', () => {
    const fixture = TestBed.createComponent(RolePortalComponent);
    const comp = fixture.componentInstance;
    receptionSpy.calls.reset();

    comp.searchText = '7000001';
    comp.loadAppointments();
    expect(comp.errorMessage).toBe('El DNI debe tener 8 dígitos numéricos.');
    expect(receptionSpy).not.toHaveBeenCalled();

    comp.searchText = '7000A001';
    comp.loadAppointments();
    expect(comp.errorMessage).toBe('El DNI debe tener 8 dígitos numéricos.');
    expect(receptionSpy).not.toHaveBeenCalled();

    comp.searchText = '70000001';
    comp.loadAppointments();
    expect(comp.errorMessage).toBe('');
    expect(receptionSpy).toHaveBeenCalledWith(undefined, undefined, '70000001');

    comp.searchText = 'Benítez';
    comp.loadAppointments();
    expect(comp.errorMessage).toBe('');
    expect(receptionSpy).toHaveBeenCalledWith(undefined, undefined, 'Benítez');

    comp.searchText = 'ana2026@sigesmed.local';
    comp.loadAppointments();
    expect(comp.errorMessage).toBe('');
    expect(receptionSpy).toHaveBeenCalledWith(undefined, undefined, 'ana2026@sigesmed.local');
  });

  it('generates recurring schedules with weekdays and rest dates (CN-MED-004)', () => {
    const fixture = TestBed.createComponent(RolePortalComponent);
    const comp = fixture.componentInstance;

    comp.toggleRecurringMode();
    expect(comp.recurringMode).toBeTrue();

    comp.recurringForm.doctorId = '1';
    comp.recurringForm.diasSemana = ['MONDAY', 'WEDNESDAY'];
    comp.recurringForm.horaInicio = '08:00';
    comp.recurringForm.horaFin = '12:00';
    comp.recurringForm.fechaDesde = '2026-11-23';
    comp.recurringForm.fechaHasta = '2026-11-27';
    comp.recurringForm.nuevaFechaDescanso = '2026-11-27';
    comp.addRestDate();

    comp.saveRecurringSchedules();
    expect(recurringSpy).toHaveBeenCalledWith({
      doctorId: 1,
      diasSemana: ['MONDAY', 'WEDNESDAY'],
      horaInicio: '08:00',
      horaFin: '12:00',
      fechaDesde: '2026-11-23',
      fechaHasta: '2026-11-27',
      diasDescanso: ['2026-11-27']
    });
    expect(comp.successMessage).toContain('Se crearon 8 horarios recurrentes');
    expect(comp.recurringMode).toBeFalse();
  });

  it('usa /administrador/transacciones en portal admin y /recepcionista/transacciones en recepción (BUG-08)', () => {
    sessionRole = 'ADMINISTRADOR';
    sectionName = 'payments';
    const adminFixture = TestBed.createComponent(RolePortalComponent);
    adminFixture.componentInstance.ngOnInit();
    expect(txAdminSpy).toHaveBeenCalledTimes(1);
    expect(txRecepSpy).not.toHaveBeenCalled();

    txAdminSpy.calls.reset();
    txRecepSpy.calls.reset();

    sessionRole = 'RECEPCIONISTA';
    sectionName = 'payments';
    const recFixture = TestBed.createComponent(RolePortalComponent);
    recFixture.componentInstance.ngOnInit();
    expect(txRecepSpy).toHaveBeenCalledTimes(1);
    expect(txAdminSpy).not.toHaveBeenCalled();
  });

  it('gestiona farmacia admin (listar, RxNorm, crear, reponer), reportes Excel e integraciones', () => {
    sessionRole = 'ADMINISTRADOR';
    sectionName = 'pharmacy';
    const farmFixture = TestBed.createComponent(RolePortalComponent);
    const farmComp = farmFixture.componentInstance;
    farmComp.ngOnInit();
    expect(farmComp.medicamentos.length).toBe(1);
    expect(farmComp.lowStockCount).toBe(1);

    farmComp.rxQuery = 'Paracetamol';
    farmComp.buscarRxNormAdmin();
    expect(rxAdminSpy).toHaveBeenCalledWith('Paracetamol');
    farmComp.seleccionarRxNormAdmin(farmComp.rxMatches[0]);
    expect(farmComp.medForm.rxcui).toBe('161');

    farmComp.crearMedicamentoAdmin();
    expect(crearMedSpy).toHaveBeenCalled();
    farmComp.reponerStockAdmin(farmComp.medicamentos[0], 15);
    expect(actualizarMedSpy).toHaveBeenCalledWith(1, { stock: 25 });

    // Reportes y descarga Excel
    sectionName = 'reports';
    const repFixture = TestBed.createComponent(RolePortalComponent);
    const repComp = repFixture.componentInstance;
    repComp.reporteFiltro = { desde: '2026-12-01', hasta: '2026-12-31' };
    repComp.cargarResumenReportes();
    expect(resumenRepSpy).toHaveBeenCalledWith('2026-12-01', '2026-12-31');
    expect(repComp.reporteResumen?.total).toBe(12);

    spyOn(URL, 'createObjectURL').and.returnValue('blob:xlsx');
    spyOn(URL, 'revokeObjectURL');
    const a = document.createElement('a');
    spyOn(a, 'click');
    const origCreate = document.createElement.bind(document);
    spyOn(document, 'createElement').and.callFake((tag: string) => (tag === 'a' ? a : origCreate(tag)));
    repComp.descargarExcelReportes();
    expect(excelRepSpy).toHaveBeenCalledWith('2026-12-01', '2026-12-31');

    // Integraciones y verificación de pago
    sectionName = 'integrations';
    const intFixture = TestBed.createComponent(RolePortalComponent);
    intFixture.componentInstance.ngOnInit();
    expect(estadoIntSpy).toHaveBeenCalled();
    expect(intFixture.componentInstance.integracionesEstado.length).toBe(1);

    intFixture.componentInstance.verificarTransaccionMp('PAY-1');
    expect(verifMpSpy).toHaveBeenCalledWith('PAY-1');
    expect(intFixture.componentInstance.successMessage).toContain('APROBADO');
  });

  it('cubre flujos de médicos, horarios, recepcionistas, ventanilla presencial, RENIEC y perfil', () => {
    sessionRole = 'ADMINISTRADOR';
    sectionName = 'doctors';
    const docsComp = TestBed.createComponent(RolePortalComponent).componentInstance;
    docsComp.ngOnInit();
    expect(docsComp.filteredDoctors.length).toBe(1);
    expect(docsComp.specialtyFilterOptions).toEqual(['Pediatría']);
    docsComp.setDoctorPage(1);
    docsComp.toggleDoctor(docsComp.doctors[0]);
    expect(docsComp.doctors[0].estado).toBe('INACTIVO');

    sectionName = 'doctorForm';
    const docFormComp = TestBed.createComponent(RolePortalComponent).componentInstance;
    docFormComp.ngOnInit();
    docFormComp.doctorForm = { nombre: 'Dra. Sofía', cmp: 'DEV-CMP-44', especialidadIds: [1] };
    docFormComp.saveDoctor();
    expect(docFormComp.errorMessage).toBe('');

    sectionName = 'schedules';
    const schComp = TestBed.createComponent(RolePortalComponent).componentInstance;
    schedulesSpy.and.returnValue(of([{ id: 5, doctorId: 1, doctor: 'Dr. Demo', especialidad: 'Pediatría', fecha: '2027-01-10', hora: '09:00:00', disponible: true, estado: 'DISPONIBLE' }]));
    schComp.ngOnInit();
    expect(schComp.filteredSchedules.length).toBe(1);
    schComp.setSchedulePage(1);
    spyOn(window, 'confirm').and.returnValue(true);
    schComp.deleteSchedule(schComp.schedules[0]);
    expect(schComp.schedules.length).toBe(0);

    sectionName = 'scheduleForm';
    const schForm = TestBed.createComponent(RolePortalComponent).componentInstance;
    schForm.ngOnInit();
    schForm.scheduleForm = { tipoRecurso: 'DOCTOR', doctorId: '1', servicioId: '', fecha: '2028-02-10', hora: '09:30' };
    schForm.saveSchedule();
    expect(schForm.errorMessage).toBe('');

    sectionName = 'receptionistForm';
    const recForm = TestBed.createComponent(RolePortalComponent).componentInstance;
    recForm.consultarDniReniec('48291637', true);
    expect(recForm.receptionistForm.nombre).toBe('Rosa');
    recForm.receptionistForm = {
      nombre: 'Rosa', apellidoPaterno: 'Diaz', apellidoMaterno: 'Paz',
      dni: '48291637', correo: 'rosa@sigesmed.pe', celular: '987654321', direccion: 'Ate', claveTemporal: 'ClaveSegura123'
    };
    recForm.saveReceptionist();
    expect(recForm.errorMessage).toBe('');

    // Ventanilla recepción: pago presencial, atención, notificaciones y utilidades
    sessionRole = 'RECEPCIONISTA';
    sectionName = 'appointments';
    routeParamsRef = {};
    const recAppts = TestBed.createComponent(RolePortalComponent).componentInstance;
    const sampleAppt = { id: 10, horarioId: 5, doctorId: 1, estado: 'RESERVADA' as const, paciente: 'Ana', especialidades: ['Pediatría'], doctor: 'Dra. Carmen', fecha: '2026-12-10', hora: '09:00:00' };
    receptionSpy.and.returnValue(of([sampleAppt]));
    recAppts.ngOnInit();
    recAppts.openPaymentForm(sampleAppt);
    recAppts.paymentForm = { metodo: 'EFECTIVO', monto: '80.00' };
    recAppts.submitPayment();
    expect(recAppts.successMessage).toContain('CMP-PAGO-000001');
    recAppts.closeAppointment(sampleAppt, 'ATENDIDA');
    recAppts.cancel(sampleAppt);
    recAppts.toggleNotifications();
    recAppts.closeNotifOnEsc();
    expect(recAppts.normalizeCmpInput('0012')).toBe('DEV-CMP-0012');
    expect(recAppts.normalizeCellularInput('987-123-456')).toBe('987123456');
    expect(recAppts.statusLabel('ATENDIDA')).toBe('Atendida');
    recAppts.profileForm = { correo: 'adm2@s.pe', celular: '987654321', direccion: 'Ate' };
    recAppts.saveProfile();
    expect(recAppts.successMessage).toContain('actualizaron');
    recAppts.logout();

    // Ediciones de doctor, horario, recepcionista, reprogramación de cita en recepción y validaciones de error
    sectionName = 'edit';
    routeParamsRef['id'] = '10';
    const editAppt = TestBed.createComponent(RolePortalComponent).componentInstance;
    editAppt.ngOnInit();
    expect(editAppt.appointment?.id).toBe(10);
    expect(editAppt.appointmentSlots.length).toBe(1);
    editAppt.selectedSlotId = '9';
    editAppt.rescheduleDate = '2028-03-15';
    editAppt.rescheduleAppointment();
    expect(editAppt.successMessage).toContain('reprogramó');

    sectionName = 'doctorEditForm';
    const docEdit = TestBed.createComponent(RolePortalComponent).componentInstance;
    docEdit.ngOnInit();
    expect(docEdit.doctorForm.nombre).toBe('Dr. Demo');
    docEdit.saveDoctor();

    sectionName = 'scheduleEditForm';
    const schEdit = TestBed.createComponent(RolePortalComponent).componentInstance;
    schEdit.ngOnInit();
    schEdit.scheduleForm.fecha = '2028-04-01';
    schEdit.saveSchedule();

    sectionName = 'receptionistEditForm';
    const recEdit = TestBed.createComponent(RolePortalComponent).componentInstance;
    recEdit.ngOnInit();
    recEdit.saveReceptionist();

    // Validaciones de formularios, horarios recurrentes, contadores y fallos HTTP
    sessionRole = 'ADMINISTRADOR';
    sectionName = 'overview';
    const ovComp = TestBed.createComponent(RolePortalComponent).componentInstance;
    ovComp.ngOnInit();
    expect(ovComp.sectionTitle).toBe('Panel general');
    expect(ovComp.sectionDescription).toContain('Resumen operativo');
    expect(ovComp.totalStockUnits).toBeGreaterThanOrEqual(0);
    ovComp.toggleRecurringMode();
    ovComp.toggleRecurringDay('FRIDAY');
    ovComp.toggleRecurringDay('FRIDAY');
    ovComp.recurringForm.diasDescanso = ['2027-01-01'];
    ovComp.removeRestDate('2027-01-01');
    expect(ovComp.recurringForm.diasDescanso.length).toBe(0);
    ovComp.saveRecurringSchedules();
    expect(ovComp.errorMessage).toContain('Completa el médico');

    const failFn = (ovComp as unknown as { showFailure(e: unknown, f: string): void }).showFailure.bind(ovComp);
    failFn({ status: 0 }, 'f');
    expect(ovComp.errorMessage).toContain('No se pudo conectar');
    failFn({ status: 401 }, 'f');
    expect(ovComp.errorMessage).toContain('sesión ha expirado');
    failFn({ status: 403 }, 'f');
    expect(ovComp.errorMessage).toContain('Acceso denegado');
    failFn({ status: 409 }, 'f');
    expect(ovComp.errorMessage).toContain('conflicto');
    expect(ovComp.normalizeDniInput('7000A123456')).toBe('70001234');
    expect(ovComp.normalizeSearchInput('1234567890')).toBe('12345678');
  });
});
