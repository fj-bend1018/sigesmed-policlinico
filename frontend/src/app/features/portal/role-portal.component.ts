import { CommonModule } from '@angular/common';
import { Component, HostListener, OnInit, Optional } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { forkJoin } from 'rxjs';
import { Appointment, AppointmentApiService, AvailableSlot, ComplementaryService, Specialty } from '../../core/appointments/appointment-api.service';
import { DniLookupResult, FeriadoPeru, IntegracionesApiService, MedicamentoItem, RxNormMatch, TransaccionPago } from '../../core/integrations/integraciones-api.service';
import { AccountProfile, DoctorRecord, PaymentReceipt, ReceptionistRecord, ScheduleRecord, WorkspaceApiService } from '../../core/workspaces/workspace-api.service';
import { AuthService } from '../../core/auth/auth.service';
import { UserRole } from '../../core/auth/auth.models';
import { DNI_PATTERN, hasValidEmail, hasValidOptionalLength, hasValidOptionalPeruMobile, isValidIsoDate } from '../../core/forms/field-rules';
import { doctorAvatarUrl } from '../../core/utils/doctor-avatar';
import { PortalNotification, loadReadNotificationIds, persistReadNotificationIds } from '../../core/utils/notifications';
import { ClinicMapComponent } from '../../shared/clinic-map/clinic-map.component';

type PortalSection = 'appointments' | 'edit' | 'history' | 'profile' | 'payments'
  | 'overview' | 'specialties' | 'pharmacy' | 'reports' | 'integrations' | 'settings'
  | 'doctors' | 'schedules' | 'receptionists'
  | 'doctorForm' | 'doctorEditForm' | 'scheduleForm' | 'scheduleEditForm' | 'receptionistForm' | 'receptionistEditForm';
interface PortalNavigationItem { key: PortalSection; label: string; icon: string; link: string; }

@Component({
    selector: 'app-role-portal',
    imports: [CommonModule, FormsModule, RouterLink, ClinicMapComponent],
    templateUrl: './role-portal.component.html',
    styleUrl: './role-portal.component.scss'
})
export class RolePortalComponent implements OnInit {
  readonly role: UserRole;
  readonly navigation: PortalNavigationItem[];
  readonly weekdays = ['Lunes', 'Martes', 'Miércoles', 'Jueves', 'Viernes', 'Sábado', 'Domingo'];
  readonly activeSection: PortalSection;
  readonly recordId: number;
  readonly todayDate = new Date();
  mobileMenuOpen = false;
  notifOpen = false;
  doctorPage = 1;
  readonly doctorPageSize = 8;
  scheduleSearch = '';
  scheduleStatusFilter = '';
  schedulePage = 1;
  readonly schedulePageSize = 10;
  appointments: Appointment[] = [];
  appointment: Appointment | null = null;
  paymentTarget: Appointment | null = null;
  paymentForm = { metodo: '', monto: '' };
  paymentReceipt: PaymentReceipt | null = null;
  appointmentSlots: AvailableSlot[] = [];
  selectedSlotId = '';
  rescheduleDate = '';
  searchText = '';
  appointmentDate = '';
  profile: AccountProfile | null = null;

  doctorAvatar(name: string, index: number): string {
    return doctorAvatarUrl(name, index, this.doctors);
  }
  profileForm = { correo: '', celular: '', direccion: '' };
  doctors: DoctorRecord[] = [];
  specialties: Specialty[] = [];
  complementaryServices: ComplementaryService[] = [];
  schedules: ScheduleRecord[] = [];
  receptionists: ReceptionistRecord[] = [];
  doctorForm = { nombre: '', cmp: 'DEV-CMP-', especialidadIds: [] as number[] };
  scheduleForm: { tipoRecurso: 'DOCTOR' | 'SERVICIO'; doctorId: string; servicioId: string; fecha: string; hora: string } =
    { tipoRecurso: 'DOCTOR', doctorId: '', servicioId: '', fecha: '', hora: '' };
  recurringMode = false;
  readonly weekdayOptions = [
    { value: 'MONDAY', label: 'Lunes' },
    { value: 'TUESDAY', label: 'Martes' },
    { value: 'WEDNESDAY', label: 'Miércoles' },
    { value: 'THURSDAY', label: 'Jueves' },
    { value: 'FRIDAY', label: 'Viernes' },
    { value: 'SATURDAY', label: 'Sábado' },
    { value: 'SUNDAY', label: 'Domingo' }
  ];
  recurringForm: {
    doctorId: string;
    diasSemana: string[];
    horaInicio: string;
    horaFin: string;
    fechaDesde: string;
    fechaHasta: string;
    diasDescanso: string[];
    nuevaFechaDescanso: string;
  } = {
    doctorId: '',
    diasSemana: ['MONDAY', 'WEDNESDAY'],
    horaInicio: '08:00',
    horaFin: '12:00',
    fechaDesde: '',
    fechaHasta: '',
    diasDescanso: [],
    nuevaFechaDescanso: ''
  };
  receptionistForm = {
    nombre: '', apellidoPaterno: '', apellidoMaterno: '', dni: '', correo: '', celular: '', direccion: '', claveTemporal: ''
  };
  loading = false;
  saving = false;
  errorMessage = '';
  successMessage = '';
  doctorSearch = '';
  doctorSpecialtyFilter = '';

  reniecDniQuery = '';
  reniecResultado: DniLookupResult | null = null;
  transacciones: TransaccionPago[] = [];
  paymentConfirmandoId: number | null = null;
  feriadosPeru: FeriadoPeru[] = [];
  medicamentos: MedicamentoItem[] = [];
  recetasRecientes: Array<{ id: number; paciente: string; doctor: string; estado: string; fecha: string }> = [];
  medForm: MedicamentoItem = { codigo: '', rxcui: '', nombre: '', presentacion: 'Tableta', stock: 20, precio: 1.5 };
  rxQuery = '';
  rxMatches: RxNormMatch[] = [];
  rxSearching = false;
  private rxDebounceTimer: ReturnType<typeof setTimeout> | null = null;
  private rxSearchSeq = 0;
  reporteFiltro = { desde: '', hasta: '' };
  reporteResumen: { total: number; atendidas: number; ausencias: number; servicios: number } | null = null;
  integracionesEstado: Array<{ nombre: string; categoria: string; activo: boolean; detalle: string }> = [];
  appointmentsLoaded = false;
  private readNotifIds = new Set<string>();
  private readonly notifScopeKey: string;

  constructor(private readonly auth: AuthService, route: ActivatedRoute, private readonly api: WorkspaceApiService,
      private readonly appointmentApi: AppointmentApiService, private readonly router: Router,
      @Optional() private readonly integracionesApi: IntegracionesApiService) {
    const session = auth.currentSession() as ({ rol?: UserRole; dni?: string; identifier?: string } | null);
    this.role = session?.rol ?? 'RECEPCIONISTA';
    this.activeSection = (route.snapshot.data['section'] as PortalSection | undefined)
      ?? (this.role === 'ADMINISTRADOR' ? 'doctors' : 'appointments');
    this.recordId = Number(route.snapshot.paramMap.get('id'));
    this.notifScopeKey = `${this.role.toLowerCase()}_${session?.dni ?? session?.identifier ?? 'staff'}`;
    this.readNotifIds = loadReadNotificationIds(this.notifScopeKey);
    this.navigation = this.role === 'ADMINISTRADOR'
      ? [
          { key: 'overview', label: 'Panel general', icon: '▦', link: '/administrador/resumen' },
          { key: 'doctors', label: 'Médicos', icon: '✚', link: '/administrador/doctores' },
          { key: 'specialties', label: 'Especialidades', icon: '♥', link: '/administrador/especialidades' },
          { key: 'schedules', label: 'Horarios', icon: '▣', link: '/administrador/horarios' },
          { key: 'receptionists', label: 'Recepcionistas', icon: '♙', link: '/administrador/recepcionistas' },
          { key: 'pharmacy', label: 'Farmacia', icon: '✦', link: '/administrador/farmacia' },
          { key: 'payments', label: 'Pagos', icon: '💳', link: '/administrador/pagos' },
          { key: 'reports', label: 'Reportes', icon: '▤', link: '/administrador/reportes' },
          { key: 'integrations', label: 'Integraciones', icon: '◈', link: '/administrador/integraciones' },
          { key: 'settings', label: 'Datos del policlínico', icon: '⚙', link: '/administrador/policlinico' },
          { key: 'profile', label: 'Perfil', icon: '○', link: '/administrador/perfil' }
        ]
      : [
          { key: 'appointments', label: 'Citas', icon: '▣', link: '/recepcionista/citas' },
          { key: 'payments', label: 'Pagos y comprobantes', icon: '💳', link: '/recepcionista/pagos' },
          { key: 'history', label: 'Historial total', icon: '▤', link: '/recepcionista/historial' },
          { key: 'profile', label: 'Perfil', icon: '○', link: '/recepcionista/perfil' }
        ];
  }

  ngOnInit(): void {
    switch (this.activeSection) {
      case 'appointments': case 'history': this.loadAppointments(); break;
      case 'payments': this.loadPayments(); break;
      case 'profile': this.loadProfile(); break;
      case 'edit': this.loadAppointment(); break;
      case 'doctors': this.loadDoctors(); break;
      case 'doctorForm': this.loadDoctorForm(false); break;
      case 'doctorEditForm': this.loadDoctorForm(true); break;
      case 'schedules':
        this.loadSchedules();
        if (this.integracionesApi) {
          this.integracionesApi.feriados(new Date().getFullYear()).subscribe({ next: f => (this.feriadosPeru = f), error: () => {} });
        }
        break;
      case 'scheduleForm': this.loadScheduleForm(false); break;
      case 'scheduleEditForm': this.loadScheduleForm(true); break;
      case 'receptionists': this.loadReceptionists(); break;
      case 'receptionistForm': this.loadReceptionistForm(false); break;
      case 'receptionistEditForm': this.loadReceptionistForm(true); break;
      case 'overview': this.loadOverview(); break;
      case 'specialties': this.loadSpecialtiesOverview(); break;
      case 'pharmacy': this.loadPharmacy(); break;
      case 'reports': this.cargarResumenReportes(); break;
      case 'integrations': this.loadIntegrations(); break;
      case 'settings': this.loading = false; break;
    }
  }

  private loadOverview(): void {
    this.loading = true;
    forkJoin({
      doctors: this.api.doctors(),
      schedules: this.api.schedules(),
      receptionists: this.api.receptionists(),
      specialties: this.appointmentApi.specialties()
    }).subscribe({
      next: ({ doctors, schedules, receptionists, specialties }) => {
        this.doctors = doctors;
        this.schedules = schedules;
        this.receptionists = receptionists;
        this.specialties = specialties;
        this.recomputeDoctorAnalytics();
        this.recomputeScheduleAnalytics();
        this.loading = false;
      },
      error: () => { this.loading = false; }
    });
  }

  private loadSpecialtiesOverview(): void {
    this.loading = true;
    forkJoin({
      specialties: this.appointmentApi.specialties(),
      services: this.appointmentApi.complementaryServices(),
      doctors: this.api.doctors()
    }).subscribe({
      next: ({ specialties, services, doctors }) => {
        this.specialties = specialties;
        this.complementaryServices = services;
        this.doctors = doctors;
        this.loading = false;
      },
      error: () => { this.loading = false; }
    });
  }

  doctorsForSpecialty(specName: string): number {
    return this.doctors.filter(d => d.estado === 'ACTIVO' && d.especialidades.includes(specName)).length;
  }

  shortSpecialtyLabel(label: string): string {
    const map: Record<string, string> = {
      'Otorrinolaringología': 'ORL',
      'Odontología pediátrica': 'Odontol.',
      'Psicología infantil': 'Psicología',
      'Pediatría general': 'Pediatría',
      'Medicina familiar': 'Medicina',
      'Nutrición': 'Nutrición'
    };
    if (map[label]) return map[label];
    const firstWord = (label || '').trim().split(/\s+/)[0] || '';
    return firstWord.length > 10 ? `${firstWord.slice(0, 9)}.` : firstWord;
  }

  consultarDniReniec(dni: string, fillReceptionistForm = false): void {
    if (!this.integracionesApi) return;
    const clean = (dni ?? '').replace(/\D/g, '').slice(0, 8);
    if (clean.length !== 8) {
      this.errorMessage = 'El DNI debe tener 8 dígitos numéricos para consultar RENIEC.';
      return;
    }
    this.errorMessage = '';
    this.integracionesApi.consultarDni(clean).subscribe({
      next: res => {
        this.reniecResultado = res;
        if (fillReceptionistForm && res.nombres) {
          this.receptionistForm.nombre = res.nombres;
          this.receptionistForm.apellidoPaterno = res.apellidoPaterno;
          this.receptionistForm.apellidoMaterno = res.apellidoMaterno;
        }
      },
      error: () => { this.errorMessage = 'No se pudo consultar RENIEC.'; }
    });
  }

  loadPayments(): void {
    if (!this.integracionesApi) return;
    this.loading = true;
    const req$ = this.isAdmin
      ? this.integracionesApi.listarTransaccionesAdmin()
      : this.integracionesApi.listarTransacciones();
    req$.subscribe({
      next: tx => { this.transacciones = tx; this.loading = false; },
      error: () => { this.loading = false; }
    });
  }

  verificarTransaccionMp(externalId: string): void {
    if (!this.integracionesApi || !externalId) return;
    this.integracionesApi.verificarPagoMp(externalId).subscribe({
      next: res => {
        this.successMessage = `Mercado Pago (${res.paymentId}): ${res.estado}`;
        this.loadPayments();
      }
    });
  }

  esPagoWalletPendiente(tx: TransaccionPago): boolean {
    return ['YAPE', 'PLIN'].includes(tx.proveedor.toUpperCase()) && tx.estado === 'PENDIENTE_VERIFICACION';
  }

  paymentProviderLabel(provider: string): string {
    if (provider === 'MERCADOPAGO_SANDBOX' || provider === 'MERCADOPAGO_TARJETA') return 'Mercado Pago · Tarjeta';
    if (provider === 'PASARELA_INTERNA') return 'Pasarela interna';
    if (provider === 'YAPE') return 'Yape';
    if (provider === 'PLIN') return 'Plin';
    return provider.replaceAll('_', ' ');
  }

  confirmarPagoWallet(tx: TransaccionPago): void {
    if (!this.integracionesApi || this.paymentConfirmandoId !== null || !this.esPagoWalletPendiente(tx)) return;
    this.paymentConfirmandoId = tx.id;
    this.errorMessage = '';
    this.successMessage = '';
    this.integracionesApi.confirmarPagoWallet(tx.id).subscribe({
      next: () => {
        this.paymentConfirmandoId = null;
        this.successMessage = 'Pago verificado. La cita quedó confirmada.';
        this.loadPayments();
      },
      error: error => {
        this.paymentConfirmandoId = null;
        this.showFailure(error, 'No se pudo confirmar el pago. Actualiza la lista e inténtalo nuevamente.');
      }
    });
  }

  descargarTicketPdf(citaId: number): void {
    if (!this.integracionesApi) return;
    this.integracionesApi.descargarTicketPdf(citaId).subscribe({
      next: blob => {
        const url = URL.createObjectURL(blob);
        const a = document.createElement('a');
        a.href = url;
        a.download = `ticket-cita-${citaId}.pdf`;
        a.click();
        URL.revokeObjectURL(url);
      }
    });
  }

  loadPharmacy(): void {
    if (!this.integracionesApi) return;
    this.loading = true;
    forkJoin({
      meds: this.integracionesApi.listarMedicamentosAdmin(),
      recetas: this.integracionesApi.recetasRecientesAdmin()
    }).subscribe({
      next: ({ meds, recetas }) => {
        this.medicamentos = meds;
        this.recetasRecientes = recetas;
        this.loading = false;
      },
      error: () => { this.loading = false; }
    });
  }

  onRxQueryAdminChange(value: string): void {
    this.rxQuery = value;
    if (this.rxDebounceTimer) {
      clearTimeout(this.rxDebounceTimer);
      this.rxDebounceTimer = null;
    }
    if (value.trim().length < 2) {
      this.rxSearchSeq++;
      this.rxMatches = [];
      this.rxSearching = false;
      return;
    }
    this.rxSearching = true;
    this.rxDebounceTimer = setTimeout(() => {
      this.rxDebounceTimer = null;
      this.buscarRxNormAdmin();
    }, 300);
  }

  buscarRxNormAdmin(): void {
    const query = this.rxQuery.trim();
    if (!this.integracionesApi || query.length < 2) {
      this.rxMatches = [];
      this.rxSearching = false;
      return;
    }
    const seq = ++this.rxSearchSeq;
    this.rxSearching = true;
    this.integracionesApi.buscarRxNorm(query).subscribe({
      next: m => {
        if (seq !== this.rxSearchSeq || this.rxQuery.trim().length < 2) return;
        this.rxMatches = m;
        this.rxSearching = false;
      },
      error: () => {
        if (seq !== this.rxSearchSeq) return;
        this.rxMatches = [];
        this.rxSearching = false;
      }
    });
  }

  limpiarBusquedaRxAdmin(): void {
    if (this.rxDebounceTimer) {
      clearTimeout(this.rxDebounceTimer);
      this.rxDebounceTimer = null;
    }
    this.rxSearchSeq++;
    this.rxQuery = '';
    this.rxMatches = [];
    this.rxSearching = false;
  }

  seleccionarRxNormAdmin(m: RxNormMatch): void {
    this.medForm.nombre = m.nombre;
    this.medForm.rxcui = m.rxcui;
    if (!this.medForm.codigo) this.medForm.codigo = `RX-${m.rxcui}`;
    this.limpiarBusquedaRxAdmin();
  }

  crearMedicamentoAdmin(): void {
    if (!this.integracionesApi || this.saving) return;
    this.saving = true;
    this.integracionesApi.crearMedicamentoAdmin(this.medForm).subscribe({
      next: () => {
        this.saving = false;
        this.medForm = { codigo: '', rxcui: '', nombre: '', presentacion: 'Tableta', stock: 20, precio: 1.5 };
        this.successMessage = 'Medicamento registrado en farmacia.';
        this.loadPharmacy();
      },
      error: () => { this.saving = false; this.errorMessage = 'No se pudo guardar el medicamento.'; }
    });
  }

  reponerStockAdmin(med: MedicamentoItem, delta = 10): void {
    if (!this.integracionesApi || !med.id) return;
    this.integracionesApi.actualizarMedicamentoAdmin(med.id, { stock: (med.stock || 0) + delta }).subscribe({
      next: () => this.loadPharmacy()
    });
  }

  cargarResumenReportes(): void {
    if (!this.integracionesApi) return;
    this.loading = true;
    this.integracionesApi.resumenReportesAdmin(this.reporteFiltro.desde, this.reporteFiltro.hasta).subscribe({
      next: r => { this.reporteResumen = r; this.loading = false; },
      error: () => { this.loading = false; }
    });
  }

  descargarExcelReportes(): void {
    if (!this.integracionesApi) return;
    this.integracionesApi.descargarReporteExcel(this.reporteFiltro.desde, this.reporteFiltro.hasta).subscribe({
      next: blob => {
        const url = URL.createObjectURL(blob);
        const a = document.createElement('a');
        a.href = url;
        a.download = 'reporte-citas-sigesmed.xlsx';
        a.click();
        URL.revokeObjectURL(url);
      }
    });
  }

  loadIntegrations(): void {
    if (!this.integracionesApi) return;
    this.loading = true;
    this.integracionesApi.estadoIntegracionesAdmin().subscribe({
      next: list => { this.integracionesEstado = list; this.loading = false; },
      error: () => { this.loading = false; }
    });
  }

  get isAdmin(): boolean { return this.role === 'ADMINISTRADOR'; }
  get roleLabel(): string { return this.isAdmin ? 'Administrador' : 'Recepcionista'; }
  get portalTitle(): string { return this.isAdmin ? 'Portal de administración' : 'Portal de recepción'; }

  logout(): void {
    this.auth.logout().subscribe({
      next: () => this.router.navigate(['/login']),
      error: () => this.router.navigate(['/login'])
    });
  }
  get minDate(): string { return this.localDate(new Date()); }
  get activeDoctors(): DoctorRecord[] { return this.doctors.filter(doctor => doctor.estado === 'ACTIVO'); }

  get filteredDoctors(): DoctorRecord[] {
    const q = this.doctorSearch.trim().toLowerCase();
    return this.doctors.filter(doc => {
      const matchesQuery = !q || doc.nombre.toLowerCase().includes(q) || doc.cmp.toLowerCase().includes(q);
      const matchesSpec = !this.doctorSpecialtyFilter || doc.especialidades.includes(this.doctorSpecialtyFilter);
      return matchesQuery && matchesSpec;
    });
  }

  get specialtyFilterOptions(): string[] {
    const set = new Set<string>();
    this.doctors.forEach(d => d.especialidades.forEach(s => set.add(s)));
    return Array.from(set).sort((a, b) => a.localeCompare(b, 'es'));
  }

  get doctorTotalPages(): number {
    return Math.max(1, Math.ceil(this.filteredDoctors.length / this.doctorPageSize));
  }

  get pagedDoctors(): DoctorRecord[] {
    const safe = Math.min(this.doctorPage, this.doctorTotalPages);
    const start = (safe - 1) * this.doctorPageSize;
    return this.filteredDoctors.slice(start, start + this.doctorPageSize);
  }

  setDoctorPage(page: number): void {
    if (page >= 1 && page <= this.doctorTotalPages) this.doctorPage = page;
  }

  get filteredSchedules(): ScheduleRecord[] {
    const q = this.scheduleSearch.trim().toLowerCase();
    return this.schedules.filter(s => {
      const target = `${s.doctor ?? ''} ${s.servicio ?? ''} ${s.fecha}`.toLowerCase();
      const matchesQ = !q || target.includes(q);
      const matchesStatus = !this.scheduleStatusFilter
        || (this.scheduleStatusFilter === 'DISPONIBLE' && s.disponible)
        || (this.scheduleStatusFilter === 'RESERVADO' && !s.disponible);
      return matchesQ && matchesStatus;
    });
  }

  get scheduleTotalPages(): number {
    return Math.max(1, Math.ceil(this.filteredSchedules.length / this.schedulePageSize));
  }

  get pagedSchedules(): ScheduleRecord[] {
    const safe = Math.min(this.schedulePage, this.scheduleTotalPages);
    const start = (safe - 1) * this.schedulePageSize;
    return this.filteredSchedules.slice(start, start + this.schedulePageSize);
  }

  setSchedulePage(page: number): void {
    if (page >= 1 && page <= this.scheduleTotalPages) this.schedulePage = page;
  }

  get lowStockCount(): number {
    return this.medicamentos.filter(m => (m.stock || 0) <= 15).length;
  }

  get totalStockUnits(): number {
    return this.medicamentos.reduce((sum, m) => sum + (m.stock || 0), 0);
  }

  get notifications(): PortalNotification[] {
    if (this.isAdmin) {
      return [
        {
          id: 'admin-team',
          title: `Equipo clínico: ${this.activeDoctors.length} médicos activos`,
          detail: `${this.scheduleStats.available} horarios disponibles publicados.`,
          link: '/administrador/horarios',
          tone: 'emerald'
        },
        {
          id: this.lowStockCount > 0 ? `admin-low-stock-${this.lowStockCount}` : 'admin-stock-ok',
          title: this.lowStockCount > 0 ? `${this.lowStockCount} medicamento(s) con stock bajo` : 'Inventario de farmacia estable',
          detail: 'Revisa reposición y catálogo RxNorm en Farmacia.',
          link: '/administrador/farmacia',
          tone: this.lowStockCount > 0 ? 'gold' : 'emerald'
        },
        {
          id: 'admin-integrations',
          title: 'Panel de integraciones y APIs',
          detail: 'Consulta el estado en vivo de RENIEC, Mercado Pago, Google Maps y Gemini.',
          link: '/administrador/integraciones',
          tone: 'emerald'
        }
      ];
    }
    const items: PortalNotification[] = [];
    if (this.appointmentsLoaded) {
      if (this.receptionStats.pending > 0) {
        items.push({
          id: `rec-pending-${this.receptionStats.pending}`,
          title: `${this.receptionStats.pending} cita(s) por atender o confirmar`,
          detail: 'Registra llegadas, cobros presenciales y tickets PDF + QR.',
          link: '/recepcionista/citas',
          tone: 'gold'
        });
      } else {
        items.push({
          id: 'rec-pending-clear',
          title: 'Ventanilla al día',
          detail: 'No hay citas pendientes por atender o confirmar en este momento.',
          link: '/recepcionista/citas',
          tone: 'emerald'
        });
      }
    }
    items.push({
      id: 'rec-payments',
      title: 'Pagos y comprobantes Mercado Pago',
      detail: 'Verifica transacciones digitales y emite comprobantes.',
      link: '/recepcionista/pagos',
      tone: 'emerald'
    });
    return items;
  }

  isNotificationRead(id: string): boolean {
    return this.readNotifIds.has(id);
  }

  get unreadNotificationCount(): number {
    return this.notifications.filter(n => !this.readNotifIds.has(n.id)).length;
  }

  toggleNotifications(): void {
    this.notifOpen = !this.notifOpen;
    if (this.notifOpen) {
      this.markAllNotificationsRead();
    }
  }

  markNotificationRead(id: string): void {
    this.readNotifIds.add(id);
    persistReadNotificationIds(this.notifScopeKey, this.readNotifIds);
    this.notifOpen = false;
  }

  markAllNotificationsRead(): void {
    this.notifications.forEach(n => this.readNotifIds.add(n.id));
    persistReadNotificationIds(this.notifScopeKey, this.readNotifIds);
  }

  @HostListener('document:keydown.escape')
  closeNotifOnEsc(): void {
    this.notifOpen = false;
  }

  doctorSpecialtyStats: Array<{ label: string; count: number; pct: number; barPct: number; color: string; dashArray: string; dashOffset: number }> = [];
  scheduleTimeBuckets: Array<{ label: string; count: number; pct: number; peak: boolean }> = [];
  receptionTimeBuckets: Array<{ label: string; count: number; pct: number; peak: boolean }> = [];
  receptionStatusDonut: Array<{ label: string; count: number; color: string; dashArray: string; dashOffset: number }> = [];

  private recomputeDoctorAnalytics(): void {
    const palette = ['#06331E', '#0A4D2E', '#147A49', '#D4AF37', '#2E8B57', '#6B9E78'];
    const counts = new Map<string, number>();
    this.doctors.forEach(d => {
      d.especialidades.forEach(spec => counts.set(spec, (counts.get(spec) ?? 0) + 1));
    });
    const entries = Array.from(counts.entries()).sort((a, b) => b[1] - a[1]);
    const total = entries.reduce((acc, [, c]) => acc + c, 0) || 1;
    const maxCount = entries.reduce((m, [, c]) => Math.max(m, c), 1);
    const circumference = 2 * Math.PI * 38;
    let offset = 0;
    this.doctorSpecialtyStats = entries.map(([label, count], idx) => {
      const pct = Math.round((count / total) * 100);
      const arc = (count / total) * circumference;
      const item = {
        label,
        count,
        pct,
        barPct: Math.max(18, Math.round((count / maxCount) * 100)),
        color: palette[idx % palette.length],
        dashArray: `${arc.toFixed(2)} ${(circumference - arc).toFixed(2)}`,
        dashOffset: -offset
      };
      offset += arc;
      return item;
    });
  }

  get scheduleStats(): { total: number; available: number; reserved: number; pctAvailable: number } {
    const total = this.schedules.length;
    const available = this.schedules.filter(s => s.disponible).length;
    const reserved = total - available;
    const pctAvailable = total ? Math.round((available / total) * 100) : 0;
    return { total, available, reserved, pctAvailable };
  }

  private recomputeScheduleAnalytics(): void {
    this.scheduleTimeBuckets = this.buildTimeBuckets(this.schedules.map(s => s.hora));
  }

  get receptionStats(): { total: number; pending: number; attended: number; cancelledOrMissed: number } {
    const total = this.appointments.length;
    const pending = this.appointments.filter(a => a.estado === 'RESERVADA' || a.estado === 'CONFIRMADA').length;
    const attended = this.appointments.filter(a => a.estado === 'ATENDIDA').length;
    const cancelledOrMissed = this.appointments.filter(a => a.estado === 'CANCELADA' || a.estado === 'NO_ASISTIO').length;
    return { total, pending, attended, cancelledOrMissed };
  }

  private recomputeReceptionAnalytics(): void {
    this.receptionTimeBuckets = this.buildTimeBuckets(this.appointments.map(a => a.hora));
    const defs = [
      { key: 'RESERVADA', label: 'Reservadas', color: '#147A49' },
      { key: 'CONFIRMADA', label: 'Confirmadas', color: '#0A4D2E' },
      { key: 'ATENDIDA', label: 'Atendidas', color: '#D4AF37' },
      { key: 'NO_ASISTIO', label: 'No asistió', color: '#C98A2C' },
      { key: 'CANCELADA', label: 'Canceladas', color: '#B84A4A' }
    ];
    const items = defs.map(d => ({
      ...d,
      count: this.appointments.filter(a => a.estado === d.key).length
    })).filter(d => d.count > 0);
    const total = items.reduce((acc, i) => acc + i.count, 0) || 1;
    const circumference = 2 * Math.PI * 38;
    let offset = 0;
    this.receptionStatusDonut = items.map(i => {
      const arc = (i.count / total) * circumference;
      const seg = {
        label: i.label,
        count: i.count,
        color: i.color,
        dashArray: `${arc.toFixed(2)} ${(circumference - arc).toFixed(2)}`,
        dashOffset: -offset
      };
      offset += arc;
      return seg;
    });
  }

  private buildTimeBuckets(hours: string[]): Array<{ label: string; count: number; pct: number; peak: boolean }> {
    const ranges = [
      { label: '08-10', min: 8, max: 10 },
      { label: '10-12', min: 10, max: 12 },
      { label: '12-14', min: 12, max: 14 },
      { label: '14-16', min: 14, max: 16 },
      { label: '16-18', min: 16, max: 18 },
      { label: '18-20', min: 18, max: 21 }
    ];
    const counts = ranges.map(r => ({
      label: r.label,
      count: hours.filter(h => {
        const hh = Number((h || '').slice(0, 2));
        return hh >= r.min && hh < r.max;
      }).length
    }));
    const max = counts.reduce((m, c) => Math.max(m, c.count), 1);
    return counts.map(c => ({
      label: c.label,
      count: c.count,
      pct: c.count === 0 ? 10 : Math.max(18, Math.round((c.count / max) * 100)),
      peak: c.count > 0 && c.count === max
    }));
  }
  normalizeCellularInput(value: string): string { return value.replace(/\D/g, '').slice(0, 9); }
  normalizeCellularInputEvent(event: Event): string {
    const input = event.target as HTMLInputElement;
    const value = this.normalizeCellularInput(input.value);
    if (input.value !== value) {
      const caret = input.selectionStart;
      input.value = value;
      if (caret !== null) input.setSelectionRange(Math.min(caret, value.length), Math.min(caret, value.length));
    }
    return value;
  }
  isInvalidCellular(value: string): boolean { return value.length > 0 && !/^[0-9]{9}$/.test(value); }
  selectInvalidCellular(event: FocusEvent, value: string): void {
    if (this.isInvalidCellular(value)) (event.target as HTMLInputElement).select();
  }
  normalizeDniInput(value: string): string { return (value ?? '').replace(/\D/g, '').slice(0, 8); }
  normalizeDniInputEvent(event: Event): string {
    const input = event.target as HTMLInputElement;
    const value = this.normalizeDniInput(input.value);
    if (input.value !== value) {
      const caret = input.selectionStart;
      input.value = value;
      if (caret !== null) input.setSelectionRange(Math.min(caret, value.length), Math.min(caret, value.length));
    }
    return value;
  }
  normalizeCmpInput(value: string): string {
    const digits = (value ?? '').replace(/\D+/g, '').slice(0, 8);
    return `DEV-CMP-${digits}`;
  }

  normalizeCmpInputEvent(event: Event): string {
    const input = event.target as HTMLInputElement;
    const value = this.normalizeCmpInput(input.value);
    if (input.value !== value) {
      input.value = value;
      input.setSelectionRange(value.length, value.length);
    }
    return value;
  }

  normalizeSearchInput(value: string): string {
    const raw = (value ?? '').slice(0, 100);
    return /^\d+$/.test(raw.trim()) ? raw.trim().slice(0, 8) : raw;
  }
  normalizeSearchInputEvent(event: Event): string {
    const input = event.target as HTMLInputElement;
    const value = this.normalizeSearchInput(input.value);
    if (input.value !== value) {
      const caret = input.selectionStart;
      input.value = value;
      if (caret !== null) input.setSelectionRange(Math.min(caret, value.length), Math.min(caret, value.length));
    }
    return value;
  }
  get visibleAppointments(): Appointment[] {
    if (this.activeSection === 'history') {
      return this.appointments.filter(item => ['ATENDIDA', 'NO_ASISTIO', 'CANCELADA'].includes(item.estado));
    }
    return this.appointments.filter(item => ['RESERVADA', 'CONFIRMADA'].includes(item.estado));
  }

  trackByNavKey(_: number, item: PortalNavigationItem): string {
    return item.key;
  }

  get sectionTitle(): string {
    const labels: Record<PortalSection, string> = {
      overview: 'Panel general', specialties: 'Especialidades y servicios', pharmacy: 'Farmacia y medicamentos',
      reports: 'Reportes e indicadores', integrations: 'Integraciones', settings: 'Datos del policlínico',
      appointments: 'Gestión de citas', payments: 'Pagos y comprobantes', edit: 'Modificar cita',
      history: 'Historial total', profile: 'Perfil',
      doctors: 'Gestión de médicos', schedules: 'Gestión de horarios', receptionists: 'Gestión de recepcionistas',
      doctorForm: 'Registrar doctor', doctorEditForm: 'Editar doctor', scheduleForm: 'Registrar horario',
      scheduleEditForm: 'Modificar horario', receptionistForm: 'Registrar recepcionista', receptionistEditForm: 'Editar recepcionista'
    };
    return labels[this.activeSection];
  }

  get sectionDescription(): string {
    const descriptions: Record<PortalSection, string> = {
      overview: 'Resumen operativo del equipo médico, horarios publicados y personal.',
      specialties: 'Áreas clínicas y servicios complementarios activos en la reserva.',
      pharmacy: 'Catálogo de medicamentos del policlínico e integración RxNorm.',
      reports: 'Indicadores operativos por rango de fechas y exportación a Excel.',
      integrations: 'Estado técnico de los servicios externos conectados en SIGESMED.',
      settings: 'Identidad institucional, canales de contacto y ubicación de la sede.',
      appointments: 'Consulta la agenda, verifica DNI con RENIEC y descarga tickets PDF.',
      payments: 'Seguimiento de pagos con tarjeta, billeteras móviles y comprobantes de cita.',
      edit: 'Selecciona un horario para reprogramar la cita.',
      history: 'Consulta el registro de citas atendidas e inasistencias.', profile: 'Información de la cuenta de acceso.',
      doctors: 'Administra el registro de médicos y sus especialidades.',
      schedules: 'Consulta y organiza los horarios de atención con feriados nacionales.',
      receptionists: 'Administra las cuentas del personal de recepción.',
      doctorForm: 'Datos del médico y sus especialidades.', doctorEditForm: 'Actualiza los datos del médico seleccionado.',
      scheduleForm: 'Asigna un horario de atención a un médico.', scheduleEditForm: 'Actualiza la fecha y hora del horario seleccionado.',
      receptionistForm: 'Registra los datos de una cuenta de recepción.', receptionistEditForm: 'Actualiza los datos de la cuenta seleccionada.'
    };
    return descriptions[this.activeSection];
  }

  loadAppointments(): void {
    const query = this.searchText.trim();
    if (/\d/.test(query) && !query.includes('@') && !/^\d{8}$/.test(query)) {
      this.errorMessage = 'El DNI debe tener 8 dígitos numéricos.';
      this.successMessage = '';
      return;
    }
    this.loading = true; this.errorMessage = '';
    this.api.receptionAppointments(undefined, this.appointmentDate || undefined, query || undefined).subscribe({
      next: items => { this.appointments = items; this.appointmentsLoaded = true; this.recomputeReceptionAnalytics(); this.loading = false; },
      error: error => { this.appointmentsLoaded = true; this.fail(error, 'No se pudo cargar la agenda.'); }
    });
  }

  loadProfile(): void {
    this.loading = true; this.errorMessage = '';
    this.api.profile().subscribe({
      next: profile => {
        this.profile = profile;
        this.profileForm = { correo: profile.correo ?? '', celular: profile.celular ?? '', direccion: profile.direccion ?? '' };
        this.loading = false;
      }, error: error => this.fail(error, 'No se pudo cargar el perfil.')
    });
  }

  saveProfile(): void {
    this.profileForm.correo = this.profileForm.correo.trim();
    this.profileForm.celular = this.profileForm.celular.trim();
    this.profileForm.direccion = this.profileForm.direccion.trim();
    if (!hasValidEmail(this.profileForm.correo)) {
      this.errorMessage = 'Ingresa un correo válido de hasta 254 caracteres.';
      return;
    }
    if (!hasValidOptionalPeruMobile(this.profileForm.celular)) {
      this.errorMessage = 'El celular debe contener exactamente 9 dígitos.';
      return;
    }
    if (!hasValidOptionalLength(this.profileForm.direccion, 300)) {
      this.errorMessage = 'La dirección admite hasta 300 caracteres.';
      return;
    }
    this.saving = true; this.errorMessage = ''; this.successMessage = '';
    this.api.updateProfile(this.profileForm).subscribe({
      next: profile => { this.profile = profile; this.successMessage = 'Los datos se actualizaron.'; this.saving = false; },
      error: error => this.fail(error, 'No se pudo actualizar el perfil.')
    });
  }

  cancel(appointment: Appointment): void {
    if (!window.confirm('¿Deseas cancelar esta cita?')) return;
    this.errorMessage = ''; this.successMessage = '';
    this.api.cancelReceptionAppointment(appointment.id, '').subscribe({
      next: () => { this.successMessage = 'La cita se canceló.'; this.loadAppointments(); },
      error: error => this.showFailure(error, 'No se pudo cancelar la cita.')
    });
  }

  closeAppointment(appointment: Appointment, state: 'ATENDIDA' | 'NO_ASISTIO'): void {
    const label = state === 'ATENDIDA' ? 'marcar como atendida' : 'marcar como inasistencia';
    if (!window.confirm(`¿Deseas ${label} esta cita?`)) return;
    this.errorMessage = ''; this.successMessage = '';
    this.api.changeAppointmentState(appointment.id, state).subscribe({
      next: () => { this.successMessage = 'El estado de la cita se actualizó.'; this.loadAppointments(); },
      error: error => this.showFailure(error, 'No se pudo actualizar el estado.')
    });
  }

  openPaymentForm(appointment: Appointment): void {
    this.paymentTarget = appointment;
    this.paymentForm = { metodo: '', monto: '80.00' };
    this.paymentReceipt = null;
    this.errorMessage = '';
    this.successMessage = '';
  }

  cancelPaymentForm(): void {
    this.paymentTarget = null;
  }

  submitPayment(): void {
    if (!this.paymentTarget || this.saving) return;
    const metodo = this.paymentForm.metodo.trim();
    const monto = Number(this.paymentForm.monto);
    if (!metodo) {
      this.errorMessage = 'Selecciona un método de pago.';
      return;
    }
    if (!Number.isFinite(monto) || monto <= 0) {
      this.errorMessage = 'Ingresa un monto válido mayor a cero.';
      return;
    }
    this.saving = true;
    this.errorMessage = '';
    this.successMessage = '';
    this.api.registerReceptionPayment(this.paymentTarget.id, { metodo, monto }).subscribe({
      next: receipt => {
        this.saving = false;
        this.paymentTarget = null;
        this.paymentReceipt = receipt;
        this.successMessage = `Pago registrado (${receipt.codigoComprobante}). La cita #${receipt.citaId} pasó a CONFIRMADA.`;
        this.loadAppointments();
      },
      error: error => this.fail(error, 'No se pudo registrar el pago.')
    });
  }

  private loadAppointment(): void {
    if (!this.validRecordId()) return;
    this.loading = true; this.errorMessage = '';
    this.api.receptionAppointment(this.recordId).subscribe({
      next: item => { this.appointment = item; this.rescheduleDate = this.tomorrow(); this.loading = false; this.loadAppointmentSlots(); },
      error: error => this.fail(error, 'No se pudo consultar la cita.')
    });
  }

  loadAppointmentSlots(): void {
    if (!this.appointment || !this.rescheduleDate) return;
    if (!isValidIsoDate(this.rescheduleDate) || this.rescheduleDate < this.minDate) {
      this.appointmentSlots = [];
      this.selectedSlotId = '';
      this.errorMessage = 'Elige una fecha futura para reprogramar la cita.';
      return;
    }
    this.loading = true; this.errorMessage = '';
    const request = this.appointment.servicioId
      ? this.appointmentApi.serviceSlots(this.appointment.servicioId, this.rescheduleDate)
      : this.appointment.doctorId
        ? this.appointmentApi.slots(this.appointment.doctorId, this.rescheduleDate)
        : null;
    if (!request) {
      this.loading = false;
      this.errorMessage = 'La cita no tiene un servicio o profesional asociado para reprogramarla.';
      return;
    }
    request.subscribe({
      next: slots => { this.appointmentSlots = slots; this.selectedSlotId = ''; this.loading = false; },
      error: error => { this.appointmentSlots = []; this.fail(error, 'No se pudieron cargar horarios disponibles.'); }
    });
  }

  rescheduleAppointment(): void {
    if (!this.appointment || !this.selectedSlotId || this.saving) return;
    if (!isValidIsoDate(this.rescheduleDate) || this.rescheduleDate < this.minDate || !Number.isSafeInteger(Number(this.selectedSlotId))
        || Number(this.selectedSlotId) <= 0) {
      this.errorMessage = 'Selecciona una fecha futura y un horario disponible.';
      return;
    }
    this.saving = true; this.errorMessage = ''; this.successMessage = '';
    this.api.rescheduleReceptionAppointment(this.appointment.id, Number(this.selectedSlotId)).subscribe({
      next: () => { this.successMessage = 'La cita se reprogramó.'; this.saving = false; },
      error: error => this.fail(error, 'No se pudo reprogramar la cita.')
    });
  }

  private loadDoctors(): void {
    this.loading = true; this.errorMessage = '';
    this.api.doctors().subscribe({ next: items => { this.doctors = items; this.recomputeDoctorAnalytics(); this.loading = false; },
      error: error => this.fail(error, 'No se pudo cargar el directorio de médicos.') });
  }

  private loadDoctorForm(edit: boolean): void {
    this.loading = true; this.errorMessage = '';
    this.appointmentApi.specialties().subscribe({
      next: items => {
        this.specialties = items;
        if (!edit) { this.loading = false; return; }
        if (!this.validRecordId()) { this.loading = false; return; }
        this.api.doctor(this.recordId).subscribe({
          next: doctor => {
            this.doctorForm = { nombre: doctor.nombre, cmp: this.normalizeCmpInput(doctor.cmp), especialidadIds: [...doctor.especialidadIds] };
            this.loading = false;
          }, error: error => this.fail(error, 'No se pudo cargar el médico.')
        });
      }, error: error => this.fail(error, 'No se pudieron cargar las especialidades.')
    });
  }

  saveDoctor(): void {
    const payload = { nombre: this.doctorForm.nombre.trim(), cmp: this.normalizeCmpInput(this.doctorForm.cmp), especialidadIds: this.doctorForm.especialidadIds };
    if (this.saving) return;
    if (!payload.nombre || payload.nombre.length > 160 || !/^DEV-CMP-\d{1,8}$/.test(payload.cmp)
        || payload.especialidadIds.length === 0 || payload.especialidadIds.some(id => !Number.isSafeInteger(id) || id <= 0)) {
      this.errorMessage = 'Ingresa un nombre de hasta 160 caracteres, un CMP con formato DEV-CMP- seguido de números y al menos una especialidad.';
      return;
    }
    this.saving = true; this.errorMessage = '';
    const request = this.activeSection === 'doctorEditForm' && this.validRecordId()
      ? this.api.updateDoctor(this.recordId, payload) : this.api.createDoctor(payload);
    request.subscribe({ next: () => { this.saving = false; void this.router.navigate(['/administrador/doctores']); },
      error: error => this.fail(error, 'No se pudo guardar el médico.') });
  }

  toggleDoctor(doctor: DoctorRecord): void {
    const estado = doctor.estado === 'ACTIVO' ? 'INACTIVO' : 'ACTIVO';
    this.api.setDoctorState(doctor.id, estado).subscribe({
      next: updated => { doctor.estado = updated.estado; }, error: error => this.showFailure(error, 'No se pudo cambiar el estado del médico.')
    });
  }

  private loadSchedules(): void {
    this.loading = true; this.errorMessage = '';
    this.api.schedules().subscribe({ next: items => { this.schedules = items; this.recomputeScheduleAnalytics(); this.loading = false; },
      error: error => this.fail(error, 'No se pudieron cargar los horarios.') });
  }

  private loadScheduleForm(edit: boolean): void {
    this.loading = true; this.errorMessage = '';
    forkJoin({ doctors: this.api.doctors(), services: this.appointmentApi.complementaryServices() }).subscribe({
      next: ({ doctors, services }) => {
        this.doctors = doctors;
        this.complementaryServices = services;
        if (!edit) { this.scheduleForm.fecha = this.tomorrow(); this.loading = false; return; }
        if (!this.validRecordId()) { this.loading = false; return; }
        this.api.schedule(this.recordId).subscribe({
          next: schedule => {
            this.scheduleForm = {
              tipoRecurso: schedule.servicioId ? 'SERVICIO' : 'DOCTOR',
              doctorId: schedule.doctorId ? String(schedule.doctorId) : '',
              servicioId: schedule.servicioId ? String(schedule.servicioId) : '',
              fecha: schedule.fecha,
              hora: schedule.hora.slice(0, 5)
            };
            this.loading = false;
          }, error: error => this.fail(error, 'No se pudo cargar el horario.')
        });
      }, error: error => this.fail(error, 'No se pudieron cargar los médicos y servicios.')
    });
  }

  saveSchedule(): void {
    const doctorId = this.scheduleForm.tipoRecurso === 'DOCTOR' ? Number(this.scheduleForm.doctorId) : null;
    const servicioId = this.scheduleForm.tipoRecurso === 'SERVICIO' ? Number(this.scheduleForm.servicioId) : null;
    const payload = { doctorId, servicioId, fecha: this.scheduleForm.fecha, hora: this.scheduleForm.hora };
    if (this.saving) return;
    const validResource = doctorId !== null
      ? Number.isSafeInteger(doctorId) && doctorId > 0
      : servicioId !== null && Number.isSafeInteger(servicioId) && servicioId > 0;
    if (!validResource || !isValidIsoDate(payload.fecha)
        || payload.fecha < this.minDate || !/^([01]\d|2[0-3]):[0-5]\d$/.test(payload.hora)
        || (payload.fecha === this.minDate && payload.hora <= this.localTime(new Date()))) {
      this.errorMessage = 'Selecciona un médico o servicio y una fecha y hora futuras válidas.';
      return;
    }
    this.saving = true; this.errorMessage = '';
    const request = this.activeSection === 'scheduleEditForm' && this.validRecordId()
      ? this.api.updateSchedule(this.recordId, payload) : this.api.createSchedule(payload);
    request.subscribe({ next: () => { this.saving = false; void this.router.navigate(['/administrador/horarios']); },
      error: error => this.fail(error, 'No se pudo guardar el horario.') });
  }

  toggleRecurringMode(): void {
    this.recurringMode = !this.recurringMode;
    this.errorMessage = '';
    this.successMessage = '';
    if (!this.recurringMode) return;
    if (!this.recurringForm.fechaDesde) this.recurringForm.fechaDesde = this.tomorrow();
    if (!this.recurringForm.fechaHasta) this.recurringForm.fechaHasta = this.tomorrow();
    if (!this.doctors.length) {
      this.api.doctors().subscribe({
        next: doctors => { this.doctors = doctors; },
        error: error => this.showFailure(error, 'No se pudieron cargar los médicos.')
      });
    }
  }

  toggleRecurringDay(day: string): void {
    const idx = this.recurringForm.diasSemana.indexOf(day);
    if (idx >= 0) this.recurringForm.diasSemana.splice(idx, 1);
    else this.recurringForm.diasSemana.push(day);
  }

  addRestDate(): void {
    const fecha = this.recurringForm.nuevaFechaDescanso;
    if (!isValidIsoDate(fecha)) return;
    if (!this.recurringForm.diasDescanso.includes(fecha)) {
      this.recurringForm.diasDescanso.push(fecha);
    }
    this.recurringForm.nuevaFechaDescanso = '';
  }

  removeRestDate(fecha: string): void {
    this.recurringForm.diasDescanso = this.recurringForm.diasDescanso.filter(d => d !== fecha);
  }

  saveRecurringSchedules(): void {
    if (this.saving) return;
    const doctorId = Number(this.recurringForm.doctorId);
    const { diasSemana, horaInicio, horaFin, fechaDesde, fechaHasta, diasDescanso } = this.recurringForm;
    if (!Number.isSafeInteger(doctorId) || doctorId <= 0 || !diasSemana.length
        || !isValidIsoDate(fechaDesde) || !isValidIsoDate(fechaHasta) || fechaHasta < fechaDesde
        || !/^([01]\d|2[0-3]):[0-5]\d$/.test(horaInicio) || !/^([01]\d|2[0-3]):[0-5]\d$/.test(horaFin)
        || horaInicio >= horaFin) {
      this.errorMessage = 'Completa el médico, al menos un día de la semana y un rango válido de fechas y horas.';
      return;
    }
    this.saving = true;
    this.errorMessage = '';
    this.successMessage = '';
    this.api.createRecurringSchedules({
      doctorId,
      diasSemana: [...diasSemana],
      horaInicio,
      horaFin,
      fechaDesde,
      fechaHasta,
      diasDescanso: [...diasDescanso]
    }).subscribe({
      next: res => {
        this.saving = false;
        this.recurringMode = false;
        this.successMessage = `Se crearon ${res.creados} horarios recurrentes para ${res.doctor}.`;
        this.loadSchedules();
      },
      error: error => this.fail(error, 'No se pudieron generar los horarios recurrentes.')
    });
  }

  deleteSchedule(schedule: ScheduleRecord): void {
    if (!window.confirm('¿Eliminar este horario disponible?')) return;
    this.api.deleteSchedule(schedule.id).subscribe({
      next: () => { this.schedules = this.schedules.filter(item => item.id !== schedule.id); },
      error: error => this.showFailure(error, 'No se pudo eliminar el horario.')
    });
  }

  private loadReceptionists(): void {
    this.loading = true; this.errorMessage = '';
    this.api.receptionists().subscribe({ next: items => { this.receptionists = items; this.loading = false; },
      error: error => this.fail(error, 'No se pudo cargar el personal de recepción.') });
  }

  private loadReceptionistForm(edit: boolean): void {
    if (!edit) return;
    if (!this.validRecordId()) return;
    this.loading = true; this.errorMessage = '';
    this.api.receptionist(this.recordId).subscribe({
      next: item => {
        this.receptionistForm = { nombre: item.nombre, apellidoPaterno: item.apellidoPaterno,
          apellidoMaterno: item.apellidoMaterno ?? '', dni: item.dni, correo: item.correo,
          celular: item.celular ?? '', direccion: item.direccion ?? '', claveTemporal: '' };
        this.loading = false;
      }, error: error => this.fail(error, 'No se pudo cargar la cuenta de recepción.')
    });
  }

  saveReceptionist(): void {
    const common = {
      nombre: this.receptionistForm.nombre.trim(), apellidoPaterno: this.receptionistForm.apellidoPaterno.trim(),
      apellidoMaterno: this.receptionistForm.apellidoMaterno.trim(), correo: this.receptionistForm.correo.trim(),
      celular: this.receptionistForm.celular.trim(), direccion: this.receptionistForm.direccion.trim()
    };
    if (this.saving) return;
    const isCreate = this.activeSection !== 'receptionistEditForm';
    if (!common.nombre || common.nombre.length > 100 || !common.apellidoPaterno || common.apellidoPaterno.length > 100
        || common.apellidoMaterno.length > 100 || !hasValidEmail(common.correo)
        || !hasValidOptionalPeruMobile(common.celular) || !hasValidOptionalLength(common.direccion, 300)
        || (isCreate && !DNI_PATTERN.test(this.receptionistForm.dni.trim()))
        || (isCreate && (this.receptionistForm.claveTemporal.length < 12 || this.receptionistForm.claveTemporal.length > 18))) {
      this.errorMessage = 'Revisa los datos: nombres hasta 100 caracteres, DNI de 8 dígitos, correo válido, celular de 9 dígitos si se indica, dirección hasta 300 caracteres y contraseña temporal de 12 a 18 caracteres.';
      return;
    }
    this.saving = true; this.errorMessage = '';
    if (this.activeSection === 'receptionistEditForm' && this.validRecordId()) {
      this.api.updateReceptionist(this.recordId, common).subscribe({
        next: () => { this.saving = false; void this.router.navigate(['/administrador/recepcionistas']); },
        error: error => this.fail(error, 'No se pudo actualizar la cuenta.')
      });
      return;
    }
    this.api.createReceptionist({ ...common, dni: this.receptionistForm.dni.trim(), claveTemporal: this.receptionistForm.claveTemporal })
      .subscribe({ next: () => { this.saving = false; void this.router.navigate(['/administrador/recepcionistas']); },
        error: error => this.fail(error, 'No se pudo crear la cuenta.') });
  }

  toggleReceptionist(person: ReceptionistRecord): void {
    const estado = person.estado === 'ACTIVO' ? 'INACTIVO' : 'ACTIVO';
    this.api.setReceptionistState(person.id, estado).subscribe({
      next: updated => { person.estado = updated.estado; }, error: error => this.showFailure(error, 'No se pudo cambiar el estado de la cuenta.')
    });
  }

  specialtyLabel(appointment: Appointment): string {
    return appointment.servicio ?? appointment.especialidades.join(', ');
  }
  statusLabel(status: string): string {
    const labels: Record<string, string> = { RESERVADA: 'Reservada', CONFIRMADA: 'Confirmada', ATENDIDA: 'Atendida', CANCELADA: 'Cancelada', NO_ASISTIO: 'No asistió' };
    return labels[status] ?? status;
  }

  private validRecordId(): boolean {
    if (Number.isSafeInteger(this.recordId) && this.recordId > 0) return true;
    this.errorMessage = 'El identificador indicado no es válido.';
    return false;
  }

  private fail(error: unknown, fallback: string): void {
    this.showFailure(error, fallback);
    this.loading = false;
    this.saving = false;
  }

  private showFailure(error: unknown, fallback: string): void {
    const err = error as { status?: number; error?: { message?: string } };
    if (err?.status === 0) {
      this.errorMessage = 'No se pudo conectar con el servidor. Verifica tu conexión o que SIGESMED esté en línea.';
    } else if (err?.status === 401) {
      this.errorMessage = 'Tu sesión ha expirado. Por favor, vuelve a iniciar sesión.';
    } else if (err?.status === 403) {
      this.errorMessage = 'Acceso denegado: no tienes permisos suficientes para realizar esta acción.';
    } else if (err?.status === 409) {
      this.errorMessage = err.error?.message || 'Existe un conflicto con la solicitud (horario ocupado o con citas activas).';
    } else {
      this.errorMessage = err?.error?.message ?? fallback;
    }
  }

  private localDate(value: Date): string {
    return `${value.getFullYear()}-${String(value.getMonth() + 1).padStart(2, '0')}-${String(value.getDate()).padStart(2, '0')}`;
  }

  private localTime(value: Date): string {
    return `${String(value.getHours()).padStart(2, '0')}:${String(value.getMinutes()).padStart(2, '0')}`;
  }

  private tomorrow(): string {
    const date = new Date();
    date.setDate(date.getDate() + 1);
    return this.localDate(date);
  }
}
