import { CommonModule } from '@angular/common';
import { Component, HostListener, OnInit, Optional } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { forkJoin } from 'rxjs';
import { Appointment } from '../../core/appointments/appointment-api.service';
import { AuthService } from '../../core/auth/auth.service';
import { DniLookupResult, FeriadoPeru, IntegracionesApiService, MedicamentoItem, RxNormMatch } from '../../core/integrations/integraciones-api.service';
import { doctorAvatarUrl } from '../../core/utils/doctor-avatar';
import { PortalNotification, loadReadNotificationIds, persistReadNotificationIds } from '../../core/utils/notifications';
import { AccountProfile, ScheduleRecord, WorkspaceApiService } from '../../core/workspaces/workspace-api.service';

type DoctorSection = 'agenda' | 'consultation' | 'prescription' | 'schedules' | 'history' | 'profile';

@Component({
  standalone: true,
  selector: 'app-doctor-portal',
  imports: [CommonModule, FormsModule, RouterLink],
  templateUrl: './doctor-portal.component.html',
  styleUrl: './doctor-portal.component.scss'
})
export class DoctorPortalComponent implements OnInit {
  readonly activeSection: DoctorSection;
  readonly consultationCitaId: number;
  readonly todayDate = new Date();
  mobileMenuOpen = false;
  notifOpen = false;
  readonly navigation: Array<{ key: DoctorSection; label: string; icon: string; link: string }> = [
    { key: 'agenda', label: 'Mi agenda del día', icon: '▣', link: '/doctor/agenda' },
    { key: 'schedules', label: 'Mis horarios', icon: '◷', link: '/doctor/horarios' },
    { key: 'history', label: 'Historial clínico', icon: '▤', link: '/doctor/historial' },
    { key: 'prescription', label: 'Emitir receta', icon: '✚', link: '/doctor/recetas' },
    { key: 'profile', label: 'Mi perfil', icon: '○', link: '/doctor/perfil' }
  ];

  summary: { id: number; nombre: string; cmp: string; correo: string | null; imagen: string | null; especialidades: string[] } | null = null;
  profile: AccountProfile | null = null;
  profileForm = { correo: '' };
  savingProfile = false;
  appointments: Appointment[] = [];
  schedules: ScheduleRecord[] = [];
  timeBuckets: Array<{ label: string; count: number; pct: number; peak: boolean }> = [];
  statusDonut: Array<{ label: string; count: number; color: string; dashArray: string; dashOffset: number }> = [];
  searchText = '';
  historyFrom = '';
  historyTo = '';
  currentPage = 1;
  readonly pageSize = 6;
  loading = true;
  savingClinical = false;
  errorMessage = '';
  successMessage = '';

  feriadosPeru: FeriadoPeru[] = [];
  fichaForm = { paciente: '', dni: '', motivoConsulta: '', notasClinicas: '', diagnostico: '', finalizada: false };
  reniecCheck: DniLookupResult | null = null;

  farmaciaStock: MedicamentoItem[] = [];
  rxQuery = '';
  rxMatches: RxNormMatch[] = [];
  rxSearching = false;
  private rxDebounceTimer: ReturnType<typeof setTimeout> | null = null;
  private rxSearchSeq = 0;
  rxForm = {
    citaId: 0,
    diagnostico: '',
    indicacionesGenerales: '',
    draftMed: '',
    draftRxcui: '',
    draftMedId: null as number | null,
    draftDosis: '5 mL',
    draftFrecuencia: 'Cada 8 horas',
    draftDuracion: '7 días',
    draftIndicaciones: 'Después de alimentos'
  };
  rxItems: Array<{ medicamentoId?: number | null; nombreMedicamento: string; rxcui?: string; dosis: string; frecuencia: string; duracion: string; indicaciones: string }> = [];
  ultimaRecetaId: number | null = null;
  private readNotifIds = new Set<string>();
  private readonly notifScopeKey: string;

  constructor(
    private readonly auth: AuthService,
    private readonly api: WorkspaceApiService,
    private readonly router: Router,
    route: ActivatedRoute,
    @Optional() private readonly integracionesApi: IntegracionesApiService
  ) {
    this.activeSection = (route.snapshot.data['section'] as DoctorSection | undefined) ?? 'agenda';
    this.consultationCitaId = Number(route.snapshot.paramMap.get('id'));
    this.notifScopeKey = `doctor_${auth.currentSession()?.dni ?? 'staff'}`;
    this.readNotifIds = loadReadNotificationIds(this.notifScopeKey);
  }

  ngOnInit(): void {
    this.loadData();
    if (this.integracionesApi) {
      if (this.activeSection === 'schedules') {
        this.integracionesApi.feriados(new Date().getFullYear()).subscribe({ next: f => (this.feriadosPeru = f), error: () => {} });
      }
      if (this.activeSection === 'consultation' && Number.isSafeInteger(this.consultationCitaId) && this.consultationCitaId > 0) {
        this.integracionesApi.verFichaConsulta(this.consultationCitaId).subscribe({
          next: f => {
            this.fichaForm = {
              paciente: f.paciente, dni: f.dni, motivoConsulta: f.motivoConsulta,
              notasClinicas: f.notasClinicas, diagnostico: f.diagnostico, finalizada: f.finalizada
            };
          },
          error: () => { this.errorMessage = 'No se pudo cargar la ficha clínica de la cita.'; }
        });
      }
      if (this.activeSection === 'prescription') {
        this.integracionesApi.stockMedicamentosDoctor().subscribe({ next: s => (this.farmaciaStock = s), error: () => {} });
      }
    }
  }

  loadData(): void {
    this.loading = true;
    this.errorMessage = '';
    forkJoin({
      summary: this.api.doctorSummary(),
      profile: this.api.profile(),
      appointments: this.api.doctorAppointments(),
      schedules: this.api.doctorSchedules()
    }).subscribe({
      next: ({ summary, profile, appointments, schedules }) => {
        this.summary = summary;
        this.profile = profile;
        this.profileForm = { correo: profile.correo ?? summary.correo ?? '' };
        this.appointments = appointments;
        this.schedules = schedules;
        this.recomputeAnalytics();
        this.loading = false;
      },
      error: (err: { error?: { message?: string } }) => {
        this.errorMessage = err?.error?.message ?? 'No se pudo cargar tu agenda médica.';
        this.loading = false;
      }
    });
  }

  get avatarUrl(): string {
    return this.summary?.imagen || doctorAvatarUrl(this.summary?.nombre, 0);
  }

  get activeAppointments(): Appointment[] {
    const q = this.searchText.trim().toLowerCase();
    return this.appointments.filter(a => {
      const isPending = a.estado === 'RESERVADA' || a.estado === 'CONFIRMADA';
      const matches = !q || (a.paciente ?? '').toLowerCase().includes(q) || (a.pacienteDni ?? '').includes(q);
      return isPending && matches;
    });
  }

  get historyAppointments(): Appointment[] {
    const q = this.searchText.trim().toLowerCase();
    return this.appointments.filter(a => {
      const isClosed = a.estado === 'ATENDIDA' || a.estado === 'NO_ASISTIO' || a.estado === 'CANCELADA';
      if (!isClosed) return false;
      if (this.historyFrom && a.fecha < this.historyFrom) return false;
      if (this.historyTo && a.fecha > this.historyTo) return false;
      return !q || (a.paciente ?? '').toLowerCase().includes(q) || (a.pacienteDni ?? '').includes(q);
    });
  }

  get sectionTitle(): string {
    const map: Record<DoctorSection, string> = {
      agenda: 'Agenda de hoy',
      consultation: 'Ficha de atención',
      prescription: 'Emitir receta',
      schedules: 'Mis horarios',
      history: 'Historial clínico',
      profile: 'Mi perfil'
    };
    return map[this.activeSection];
  }

  verificarDniPaciente(dni: string): void {
    if (!this.integracionesApi || !dni) return;
    this.integracionesApi.consultarDni(dni).subscribe({
      next: res => (this.reniecCheck = res),
      error: () => {}
    });
  }

  guardarFichaClinica(finalizar: boolean): void {
    if (!this.integracionesApi || !this.consultationCitaId || this.savingClinical) return;
    this.savingClinical = true;
    this.errorMessage = '';
    this.successMessage = '';
    this.integracionesApi.guardarFichaConsulta(this.consultationCitaId, {
      motivoConsulta: this.fichaForm.motivoConsulta,
      notasClinicas: this.fichaForm.notasClinicas,
      diagnostico: this.fichaForm.diagnostico,
      finalizar
    }).subscribe({
      next: res => {
        this.savingClinical = false;
        this.fichaForm.finalizada = res.finalizada;
        this.successMessage = res.finalizada ? 'Atención finalizada y guardada.' : 'Borrador clínico guardado.';
      },
      error: () => {
        this.savingClinical = false;
        this.errorMessage = 'No se pudo guardar la ficha clínica.';
      }
    });
  }

  get groupedFarmaciaStock(): Array<MedicamentoItem & { totalStock: number }> {
    const grouped = new Map<string, MedicamentoItem & { totalStock: number }>();
    for (const item of this.farmaciaStock) {
      const key = this.normalizeMedKey(item.nombre);
      const existing = grouped.get(key);
      if (existing) {
        existing.totalStock += item.stock || 0;
      } else {
        grouped.set(key, { ...item, totalStock: item.stock || 0 });
      }
    }
    return Array.from(grouped.values());
  }

  get matchingFarmaciaStock(): Array<MedicamentoItem & { totalStock: number }> {
    const q = this.normalizeMedKey(this.rxQuery);
    if (q.length < 2) return [];
    return this.groupedFarmaciaStock.filter(m =>
      this.normalizeMedKey(m.nombre).includes(q)
      || this.normalizeMedKey(m.presentacion).includes(q)
      || (m.codigo || '').toLowerCase().includes(q)
    );
  }

  private normalizeMedKey(value?: string | null): string {
    return (value ?? '')
      .trim()
      .normalize('NFD')
      .replace(/[\u0300-\u036f]/g, '')
      .toLowerCase()
      .replace(/\s+/g, ' ');
  }

  onRxQueryChange(value: string): void {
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
      this.buscarEnRxNorm();
    }, 300);
  }

  buscarEnRxNorm(): void {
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

  limpiarBusquedaRx(): void {
    if (this.rxDebounceTimer) {
      clearTimeout(this.rxDebounceTimer);
      this.rxDebounceTimer = null;
    }
    this.rxSearchSeq++;
    this.rxQuery = '';
    this.rxMatches = [];
    this.rxSearching = false;
  }

  seleccionarRxNorm(m: RxNormMatch): void {
    this.rxForm.draftMed = m.nombre;
    this.rxForm.draftRxcui = m.rxcui;
    this.rxForm.draftMedId = null;
    this.limpiarBusquedaRx();
  }

  seleccionarStockLocal(m: MedicamentoItem): void {
    this.rxForm.draftMed = m.nombre;
    this.rxForm.draftRxcui = m.rxcui ?? '';
    this.rxForm.draftMedId = m.id ?? null;
    this.limpiarBusquedaRx();
  }

  quitarItemReceta(index: number): void {
    if (index >= 0 && index < this.rxItems.length) {
      this.rxItems.splice(index, 1);
    }
  }

  agregarItemReceta(): void {
    const nombre = this.rxForm.draftMed.trim();
    if (!nombre) return;
    this.rxItems.push({
      medicamentoId: this.rxForm.draftMedId,
      nombreMedicamento: nombre,
      rxcui: this.rxForm.draftRxcui,
      dosis: this.rxForm.draftDosis,
      frecuencia: this.rxForm.draftFrecuencia,
      duracion: this.rxForm.draftDuracion,
      indicaciones: this.rxForm.draftIndicaciones
    });
    this.rxForm.draftMed = '';
    this.rxForm.draftRxcui = '';
    this.rxForm.draftMedId = null;
  }

  emitirRecetaMedica(estado: 'BORRADOR' | 'EMITIDA'): void {
    if (!this.integracionesApi || this.savingClinical) return;
    const citaId = Number(this.rxForm.citaId) || this.appointments[0]?.id;
    if (!citaId || !this.rxItems.length) {
      this.errorMessage = 'Selecciona una cita y agrega al menos un medicamento.';
      return;
    }
    this.savingClinical = true;
    this.errorMessage = '';
    this.successMessage = '';
    this.integracionesApi.emitirReceta({
      citaId,
      diagnostico: this.rxForm.diagnostico,
      indicacionesGenerales: this.rxForm.indicacionesGenerales,
      estado,
      items: this.rxItems
    }).subscribe({
      next: res => {
        this.savingClinical = false;
        this.ultimaRecetaId = res.id;
        this.successMessage = `Receta #${res.id} (${res.estado}) registrada correctamente.`;
      },
      error: () => {
        this.savingClinical = false;
        this.errorMessage = 'No se pudo emitir la receta médica.';
      }
    });
  }

  descargarRecetaPdf(id: number): void {
    if (!this.integracionesApi) return;
    this.integracionesApi.descargarRecetaPdf(id).subscribe({
      next: blob => {
        const url = URL.createObjectURL(blob);
        const a = document.createElement('a');
        a.href = url;
        a.download = `receta-${id}.pdf`;
        a.click();
        URL.revokeObjectURL(url);
      }
    });
  }

  get nextActiveAppointment(): Appointment | null {
    return this.activeAppointments[0] ?? null;
  }

  get activeTotalPages(): number {
    return Math.max(1, Math.ceil(this.activeAppointments.length / this.pageSize));
  }

  get pagedActiveAppointments(): Appointment[] {
    const safe = Math.min(this.currentPage, this.activeTotalPages);
    const start = (safe - 1) * this.pageSize;
    return this.activeAppointments.slice(start, start + this.pageSize);
  }

  get historyTotalPages(): number {
    return Math.max(1, Math.ceil(this.historyAppointments.length / this.pageSize));
  }

  get pagedHistoryAppointments(): Appointment[] {
    const safe = Math.min(this.currentPage, this.historyTotalPages);
    const start = (safe - 1) * this.pageSize;
    return this.historyAppointments.slice(start, start + this.pageSize);
  }

  setPage(page: number, max: number): void {
    if (page >= 1 && page <= max) this.currentPage = page;
  }

  exportAgendaIcs(): void {
    const items = this.activeAppointments;
    if (!items.length) return;
    const events = items.map(a => {
      const start = `${a.fecha.replace(/-/g, '')}T${a.hora.slice(0, 5).replace(':', '')}00`;
      const [hh, mm] = a.hora.slice(0, 5).split(':').map(Number);
      const endMin = hh * 60 + mm + 30;
      const end = `${a.fecha.replace(/-/g, '')}T${String(Math.floor(endMin / 60) % 24).padStart(2, '0')}${String(endMin % 60).padStart(2, '0')}00`;
      return [
        'BEGIN:VEVENT',
        `UID:sigesmed-doc-cita-${a.id}@policlinico.pe`,
        `DTSTART;TZID=America/Lima:${start}`,
        `DTEND;TZID=America/Lima:${end}`,
        `SUMMARY:Consulta ${a.especialidades.join(', ')} - ${a.paciente}`,
        `DESCRIPTION:Cita #${a.id} · Paciente ${a.paciente} (DNI ${a.pacienteDni})`,
        'LOCATION:Policlínico Infantil Nuestra Señora del Sagrado Corazón, San Gregorio, Ate',
        'END:VEVENT'
      ].join('\r\n');
    }).join('\r\n');
    const ics = `BEGIN:VCALENDAR\r\nVERSION:2.0\r\nPRODID:-//SIGESMED//Agenda Medica//ES\r\n${events}\r\nEND:VCALENDAR`;
    const blob = new Blob([ics], { type: 'text/calendar;charset=utf-8' });
    const url = URL.createObjectURL(blob);
    const link = document.createElement('a');
    link.href = url;
    link.download = 'agenda-medica-sigesmed.ics';
    link.click();
    URL.revokeObjectURL(url);
  }

  get nextAppointmentTime(): string {
    const next = this.activeAppointments[0];
    return next ? `${next.fecha} · ${next.hora.slice(0, 5)}` : 'Sin próximas';
  }

  saveProfile(): void {
    const correo = this.profileForm.correo.trim();
    if (!correo || correo.length > 254 || this.savingProfile) return;
    this.savingProfile = true;
    this.errorMessage = '';
    this.successMessage = '';
    this.api.updateProfile({ correo, celular: null, direccion: null }).subscribe({
      next: updated => {
        this.profile = updated;
        if (this.summary) {
          this.summary = { ...this.summary, correo: updated.correo };
        }
        this.profileForm = { correo: updated.correo ?? '' };
        this.successMessage = 'Tu perfil se actualizó correctamente.';
        this.savingProfile = false;
      },
      error: (err: { error?: { message?: string } }) => {
        this.errorMessage = err?.error?.message ?? 'No se pudo actualizar tu perfil.';
        this.savingProfile = false;
      }
    });
  }

  normalizeSearchInput(value: string): string {
    const raw = (value ?? '').slice(0, 100);
    return /^\d+$/.test(raw.trim()) ? raw.trim().slice(0, 8) : raw;
  }

  normalizeSearchInputEvent(event: Event): string {
    const input = event.target as HTMLInputElement | null;
    if (!input) return '';
    const normalized = this.normalizeSearchInput(input.value);
    if (input.value !== normalized) {
      input.value = normalized;
    }
    return normalized;
  }

  get stats(): { total: number; pending: number; attended: number; other: number } {
    const total = this.appointments.length;
    const pending = this.appointments.filter(a => a.estado === 'RESERVADA' || a.estado === 'CONFIRMADA').length;
    const attended = this.appointments.filter(a => a.estado === 'ATENDIDA').length;
    const other = total - pending - attended;
    return { total, pending, attended, other };
  }

  get notifications(): PortalNotification[] {
    const items: PortalNotification[] = [];
    if (!this.loading) {
      if (this.stats.pending > 0) {
        items.push({
          id: `doctor-pending-${this.stats.pending}`,
          title: `${this.stats.pending} consulta(s) pendiente(s)`,
          detail: `Próxima atención: ${this.nextAppointmentTime}`,
          link: '/doctor/agenda',
          tone: 'gold'
        });
      } else {
        items.push({
          id: 'doctor-clear',
          title: 'Agenda al día',
          detail: 'No tienes consultas pendientes por atender en este momento.',
          link: '/doctor/agenda',
          tone: 'emerald'
        });
      }
    }
    items.push({
      id: 'doctor-rx',
      title: 'Emisión de recetas RxNorm',
      detail: 'Emite recetas médicas conectadas al stock de farmacia y descarga PDF + QR.',
      link: '/doctor/recetas',
      tone: 'emerald'
    });
    items.push({
      id: 'doctor-sched',
      title: 'Horarios y feriados Perú',
      detail: this.loading
        ? 'Consulta tus franjas programadas y feriados nacionales.'
        : `${this.schedules.length} franjas programadas para los próximos 30 días.`,
      link: '/doctor/horarios',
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

  private recomputeAnalytics(): void {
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
      count: this.appointments.filter(a => {
        const hh = Number((a.hora || '').slice(0, 2));
        return hh >= r.min && hh < r.max;
      }).length
    }));
    const max = counts.reduce((m, c) => Math.max(m, c.count), 1);
    this.timeBuckets = counts.map(c => ({
      label: c.label,
      count: c.count,
      pct: c.count === 0 ? 12 : Math.max(18, Math.round((c.count / max) * 100)),
      peak: c.count > 0 && c.count === max
    }));

    const defs = [
      { key: 'ATENDIDA', label: 'Atendidas', color: '#0A4D2E' },
      { key: 'CONFIRMADA', label: 'Confirmadas', color: '#147A49' },
      { key: 'RESERVADA', label: 'En espera', color: '#D4AF37' },
      { key: 'NO_ASISTIO', label: 'No asistió', color: '#C98A2C' },
      { key: 'CANCELADA', label: 'Canceladas', color: '#B84A4A' }
    ];
    const items = defs.map(d => ({ ...d, count: this.appointments.filter(a => a.estado === d.key).length }))
      .filter(i => i.count > 0);
    const total = items.reduce((acc, i) => acc + i.count, 0) || 1;
    const circumference = 2 * Math.PI * 38;
    let offset = 0;
    this.statusDonut = items.map(i => {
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

  markStatus(appointment: Appointment, estado: 'ATENDIDA' | 'NO_ASISTIO'): void {
    this.errorMessage = '';
    this.successMessage = '';
    this.api.changeDoctorAppointmentStatus(appointment.id, estado).subscribe({
      next: updated => {
        appointment.estado = updated.estado;
        this.recomputeAnalytics();
        this.successMessage = estado === 'ATENDIDA'
          ? 'Consulta marcada como atendida.'
          : 'Inasistencia registrada.';
      },
      error: (err: { error?: { message?: string } }) => {
        this.errorMessage = err?.error?.message ?? 'No se pudo actualizar el estado de la cita.';
      }
    });
  }

  statusLabel(status: string): string {
    const labels: Record<string, string> = {
      RESERVADA: 'En espera',
      CONFIRMADA: 'Confirmada',
      ATENDIDA: 'Atendida',
      NO_ASISTIO: 'No asistió',
      CANCELADA: 'Cancelada'
    };
    return labels[status] ?? status;
  }

  logout(): void {
    this.auth.logout().subscribe({
      next: () => this.router.navigate(['/login']),
      error: () => this.router.navigate(['/login'])
    });
  }
}
