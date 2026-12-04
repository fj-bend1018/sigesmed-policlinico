import { CommonModule } from '@angular/common';
import { Component, HostListener, OnInit, Optional } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { Appointment, AppointmentApiService, AvailableSlot } from '../../core/appointments/appointment-api.service';
import { FamiliarItem, IntegracionesApiService, RecetaResumen } from '../../core/integrations/integraciones-api.service';
import { AccountProfile, AppointmentView, WorkspaceApiService } from '../../core/workspaces/workspace-api.service';
import { AuthService } from '../../core/auth/auth.service';
import { hasValidEmail, hasValidOptionalLength, hasValidOptionalPeruMobile, isValidIsoDate } from '../../core/forms/field-rules';
import { doctorAvatarUrl } from '../../core/utils/doctor-avatar';
import { PortalNotification, loadReadNotificationIds, persistReadNotificationIds } from '../../core/utils/notifications';
import { AvatarMode, UserAvatarPrefs, avatarPresetUrl, clearUserAvatar, genderFromReniec, hasSavedUserAvatar, loadUserAvatar, resizeAvatarFile, saveUserAvatar, userInitials } from '../../core/utils/user-avatar';
import { ClinicMapComponent } from '../../shared/clinic-map/clinic-map.component';

type PatientSection = 'appointments' | 'detail' | 'history' | 'cancelled' | 'family' | 'profile' | 'editProfile' | 'reschedule' | 'help';

@Component({
  standalone: true,
  selector: 'app-patient-portal',
  imports: [CommonModule, FormsModule, RouterLink, ClinicMapComponent],
  templateUrl: './patient-portal.component.html',
  styleUrls: ['./patient-portal.component.scss']
})
export class PatientPortalComponent implements OnInit {
  readonly section: PatientSection;
  readonly fallbackDni: string;
  readonly appointmentId: number;
  readonly todayDate = new Date();
  mobileMenuOpen = false;
  notifOpen = false;
  readonly sections: Array<{ key: PatientSection; label: string; icon: string; link: string }> = [
    { key: 'appointments', label: 'Mis citas', icon: '▣', link: '/paciente/citas' },
    { key: 'history', label: 'Historial', icon: '▤', link: '/paciente/historial' },
    { key: 'cancelled', label: 'Citas canceladas', icon: '×', link: '/paciente/canceladas' },
    { key: 'family', label: 'Mi familia', icon: '♦', link: '/paciente/familia' },
    { key: 'profile', label: 'Mi perfil', icon: '○', link: '/paciente/perfil' },
    { key: 'help', label: 'Ayuda y asistente', icon: '?', link: '/paciente/ayuda' }
  ];

  appointments: Appointment[] = [];
  profile: AccountProfile | null = null;
  profileForm = { correo: '', celular: '', direccion: '' };
  appointment: Appointment | null = null;
  slots: AvailableSlot[] = [];

  historyQuery = '';
  historyFrom = '';
  historyTo = '';
  currentPage = 1;
  readonly pageSize = 6;

  helpInput = '';
  helpMessages: Array<{ sender: 'bot' | 'user'; text: string; source?: string }> = [
    {
      sender: 'bot',
      text: '¡Hola! Puedo orientarte sobre cómo reservar, reprogramar o cancelar una cita, horarios de atención y ubicación del Policlínico Infantil Nuestra Señora del Sagrado Corazón.',
      source: 'Preguntas frecuentes SIGESMED'
    }
  ];

  doctorAvatar(name: string | null | undefined, index: number): string {
    return doctorAvatarUrl(name, index);
  }
  selectedSlotId = '';
  rescheduleDate = '';
  loading = false;
  saving = false;
  errorMessage = '';
  successMessage = '';
  familiares: FamiliarItem[] = [];
  familiarForm = { dni: '', nombres: '', apellidos: '', parentesco: 'Hijo(a) / Menor a cargo' };
  recetas: RecetaResumen[] = [];
  avatarPrefs: UserAvatarPrefs = { mode: 'initials' };
  appointmentsLoaded = false;
  private readNotifIds = new Set<string>();
  private notifScopeKey: string;

  constructor(route: ActivatedRoute, private readonly auth: AuthService, private readonly router: Router,
      private readonly workspaceApi: WorkspaceApiService, private readonly appointmentApi: AppointmentApiService,
      @Optional() private readonly integracionesApi: IntegracionesApiService) {
    this.section = (route.snapshot.data['section'] as PatientSection | undefined) ?? 'appointments';
    this.fallbackDni = auth.currentSession()?.dni ?? '';
    this.appointmentId = Number(route.snapshot.paramMap.get('id'));
    this.avatarPrefs = loadUserAvatar(this.fallbackDni, auth.currentSession()?.nombre);
    this.notifScopeKey = `paciente_${this.fallbackDni || 'anon'}`;
    this.readNotifIds = loadReadNotificationIds(this.notifScopeKey);
  }

  ngOnInit(): void {
    if (this.section !== 'profile' && this.section !== 'editProfile') {
      this.workspaceApi.profile().subscribe({
        next: profile => {
          this.profile = profile;
          this.syncNotifScope(profile.dni);
          this.resolveAvatarWithReniec(profile.dni, profile.nombre);
        },
        error: () => {}
      });
    }
    if (this.section === 'appointments' || this.section === 'history' || this.section === 'cancelled') {
      this.loadAppointments();
      if (this.section === 'history' && this.integracionesApi) {
        this.integracionesApi.misRecetas().subscribe({ next: r => (this.recetas = r), error: () => {} });
      }
    } else if (this.section === 'profile' || this.section === 'editProfile') {
      this.loadProfile();
    } else if (this.section === 'family') {
      this.loadFamily();
    } else if (this.section === 'detail') {
      this.loadAppointmentDetail();
    } else if (this.section === 'reschedule') {
      this.loadAppointmentForReschedule();
    }
  }

  get title(): string {
    const titles: Record<PatientSection, string> = {
      appointments: 'Mis citas', detail: 'Detalle de tu cita', history: 'Historial de citas',
      cancelled: 'Citas canceladas', family: 'Mi familia', profile: 'Mi perfil',
      editProfile: 'Editar perfil', reschedule: 'Reprogramar cita', help: 'Asistente y preguntas'
    };
    return titles[this.section];
  }

  get description(): string {
    const descriptions: Record<PatientSection, string> = {
      appointments: 'Tu próxima atención y los documentos que necesitas, en un solo lugar.',
      detail: 'Revisa tu atención, descarga el ticket PDF con QR o agrégala a tu calendario.',
      history: 'Consulta tus atenciones anteriores y tus recetas médicas.',
      cancelled: 'Consulta el registro de citas canceladas en tu cuenta.',
      family: 'Gestiona a las personas vinculadas a tu cuenta para organizar sus atenciones.',
      profile: 'Mantén actualizados tus datos de contacto.',
      editProfile: 'Actualiza la información de contacto de tu cuenta.',
      reschedule: 'Elige una nueva fecha y horario antes de confirmar el cambio.',
      help: 'Respuestas claras sobre citas, horarios y ubicación del policlínico.'
    };
    return descriptions[this.section];
  }

  get dni(): string { return this.profile?.dni ?? this.fallbackDni; }
  get patientDisplayName(): string {
    const full = `${this.profile?.nombre ?? ''} ${this.profile?.apellidoPaterno ?? ''}`.trim();
    return full || (this.dni ? `Paciente · ${this.dni}` : 'Paciente');
  }
  get userInitials(): string {
    return userInitials(this.profile?.nombre, this.profile?.apellidoPaterno, 'P');
  }
  get userAvatarImage(): string | null {
    if (this.avatarPrefs.mode === 'photo' && this.avatarPrefs.photoDataUrl) return this.avatarPrefs.photoDataUrl;
    if (this.avatarPrefs.mode === 'male' || this.avatarPrefs.mode === 'female' || this.avatarPrefs.mode === 'neutral') {
      return avatarPresetUrl(this.avatarPrefs.mode);
    }
    return null;
  }
  get avatarSourceLabel(): string {
    if (this.avatarPrefs.mode === 'photo') return 'Foto personalizada';
    return hasSavedUserAvatar(this.dni) ? 'Identificado por RENIEC / cuenta' : 'Automático por cuenta';
  }
  resetToAutoAvatar(): void {
    clearUserAvatar(this.dni);
    this.resolveAvatarWithReniec(this.dni, this.profile?.nombre);
    this.successMessage = 'Se restauró tu avatar automático según tus datos.';
  }
  private resolveAvatarWithReniec(dni: string, nombre?: string | null): void {
    this.avatarPrefs = loadUserAvatar(dni, nombre);
    if (!hasSavedUserAvatar(dni) && /^\d{8}$/.test(dni) && this.integracionesApi) {
      this.integracionesApi.consultarDni(dni).subscribe({
        next: res => {
          if (res.nombres || res.genero) {
            const mode = genderFromReniec(res.genero, res.nombres || nombre);
            this.avatarPrefs = { mode, autoDetected: true };
            saveUserAvatar(dni, { mode });
          }
        },
        error: () => {}
      });
    }
  }
  onAvatarFileSelected(event: Event): void {
    const input = event.target as HTMLInputElement | null;
    const file = input?.files?.[0];
    if (input) input.value = '';
    if (!file) return;
    void resizeAvatarFile(file)
      .then(url => {
        this.avatarPrefs = { mode: 'photo', photoDataUrl: url, autoDetected: false };
        saveUserAvatar(this.dni, this.avatarPrefs);
        this.successMessage = 'Tu foto de perfil se actualizó en este navegador.';
      })
      .catch(() => {
        this.errorMessage = 'No se pudo procesar la imagen seleccionada.';
      });
  }
  get minDate(): string { return this.localDate(new Date()); }
  get showBackToAppointments(): boolean {
    return this.section !== 'appointments' && this.section !== 'detail';
  }

  isSectionActive(key: PatientSection): boolean {
    if (this.section === key) return true;
    if (key === 'appointments' && (this.section === 'detail' || this.section === 'reschedule')) return true;
    if (key === 'profile' && this.section === 'editProfile') return true;
    return false;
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

  get currentView(): AppointmentView {
    if (this.section === 'history') return 'HISTORIAL';
    if (this.section === 'cancelled') return 'CANCELADAS';
    return 'PROXIMAS';
  }

  loadAppointments(): void {
    this.loading = true;
    this.errorMessage = '';
    this.workspaceApi.myAppointments(this.currentView).subscribe({
      next: items => { this.appointments = items; this.appointmentsLoaded = true; this.loading = false; },
      error: error => { this.appointmentsLoaded = true; this.errorMessage = this.messageFrom(error, 'No se pudieron cargar tus citas.'); this.loading = false; }
    });
  }

  loadProfile(): void {
    this.loading = true;
    this.errorMessage = '';
    this.workspaceApi.profile().subscribe({
      next: profile => {
        this.profile = profile;
        this.syncNotifScope(profile.dni);
        this.resolveAvatarWithReniec(profile.dni, profile.nombre);
        this.profileForm = {
          correo: profile.correo ?? '', celular: profile.celular ?? '', direccion: profile.direccion ?? ''
        };
        this.loading = false;
      },
      error: error => { this.errorMessage = this.messageFrom(error, 'No se pudo cargar tu perfil.'); this.loading = false; }
    });
  }

  saveProfile(): void {
    if (this.saving) return;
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
    this.saving = true;
    this.errorMessage = '';
    this.successMessage = '';
    this.workspaceApi.updateProfile(this.profileForm).subscribe({
      next: profile => {
        this.profile = profile;
        this.profileForm = { correo: profile.correo ?? '', celular: profile.celular ?? '', direccion: profile.direccion ?? '' };
        this.successMessage = 'Tus datos se actualizaron.';
        this.saving = false;
      },
      error: error => { this.errorMessage = this.messageFrom(error, 'No se pudo actualizar tu perfil.'); this.saving = false; }
    });
  }

  cancelAppointment(appointment: Appointment): void {
    if (appointment.estado !== 'RESERVADA' || !window.confirm('¿Deseas cancelar esta cita?')) return;
    this.errorMessage = '';
    this.successMessage = '';
    this.workspaceApi.cancelMyAppointment(appointment.id, '').subscribe({
      next: () => { this.successMessage = 'La cita se canceló y su horario quedó disponible.'; this.loadAppointments(); },
      error: error => { this.errorMessage = this.messageFrom(error, 'No se pudo cancelar la cita.'); }
    });
  }

  private loadAppointmentDetail(): void {
    if (!Number.isSafeInteger(this.appointmentId) || this.appointmentId <= 0) {
      this.errorMessage = 'La cita indicada no es válida.';
      return;
    }
    this.loading = true;
    this.appointmentApi.appointment(this.appointmentId).subscribe({
      next: appointment => { this.appointment = appointment; this.loading = false; },
      error: error => { this.errorMessage = this.messageFrom(error, 'No se pudo cargar el detalle de la cita.'); this.loading = false; }
    });
  }

  get filteredAppointments(): Appointment[] {
    const q = this.historyQuery.trim().toLowerCase();
    return this.appointments.filter(a => {
      if (this.historyFrom && a.fecha < this.historyFrom) return false;
      if (this.historyTo && a.fecha > this.historyTo) return false;
      if (!q) return true;
      const spec = this.specialties(a).toLowerCase();
      const doc = (a.doctor ?? '').toLowerCase();
      return spec.includes(q) || doc.includes(q) || String(a.id).includes(q);
    });
  }

  get totalPages(): number {
    return Math.max(1, Math.ceil(this.filteredAppointments.length / this.pageSize));
  }

  get pagedAppointments(): Appointment[] {
    const safePage = Math.min(this.currentPage, this.totalPages);
    const start = (safePage - 1) * this.pageSize;
    return this.filteredAppointments.slice(start, start + this.pageSize);
  }

  setPage(page: number): void {
    if (page >= 1 && page <= this.totalPages) this.currentPage = page;
  }

  get nextAppointment(): Appointment | null {
    return this.appointments[0] ?? null;
  }

  get selectedSlotLabel(): string {
    const found = this.slots.find(s => String(s.id) === String(this.selectedSlotId));
    return found ? found.hora.slice(0, 5) : 'Por elegir';
  }

  downloadIcs(appointment: Appointment): void {
    const startParts = `${appointment.fecha.replace(/-/g, '')}T${appointment.hora.slice(0, 5).replace(':', '')}00`;
    const [hh, mm] = appointment.hora.slice(0, 5).split(':').map(Number);
    const endMinutes = hh * 60 + mm + 30;
    const endHh = String(Math.floor(endMinutes / 60) % 24).padStart(2, '0');
    const endMm = String(endMinutes % 60).padStart(2, '0');
    const endParts = `${appointment.fecha.replace(/-/g, '')}T${endHh}${endMm}00`;
    const summary = `${this.specialties(appointment)} - Policlínico Infantil`;
    const desc = appointment.doctor
      ? `Cita #${appointment.id} con ${appointment.doctor}. Policlínico Infantil Nuestra Señora del Sagrado Corazón.`
      : `Cita #${appointment.id} (${this.specialties(appointment)}). Policlínico Infantil Nuestra Señora del Sagrado Corazón.`;
    const ics = [
      'BEGIN:VCALENDAR',
      'VERSION:2.0',
      'PRODID:-//SIGESMED//Policlinico Infantil//ES',
      'BEGIN:VEVENT',
      `UID:sigesmed-cita-${appointment.id}@policlinico.pe`,
      `DTSTART;TZID=America/Lima:${startParts}`,
      `DTEND;TZID=America/Lima:${endParts}`,
      `SUMMARY:${summary}`,
      `DESCRIPTION:${desc}`,
      'LOCATION:Av. Alfonso Ugarte con Av. La Esperanza, San Gregorio, Ate, Lima',
      'BEGIN:VALARM',
      'TRIGGER:-PT60M',
      'ACTION:DISPLAY',
      'DESCRIPTION:Recordatorio de cita médica en Policlínico Infantil',
      'END:VALARM',
      'END:VEVENT',
      'END:VCALENDAR'
    ].join('\r\n');
    const blob = new Blob([ics], { type: 'text/calendar;charset=utf-8' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = `cita-${appointment.id}-sigesmed.ics`;
    a.click();
    URL.revokeObjectURL(url);
  }

  googleCalendarUrl(appointment: Appointment): string {
    const start = `${appointment.fecha.replace(/-/g, '')}T${appointment.hora.slice(0, 5).replace(':', '')}00`;
    const [hh, mm] = appointment.hora.slice(0, 5).split(':').map(Number);
    const endMinutes = hh * 60 + mm + 30;
    const endHh = String(Math.floor(endMinutes / 60) % 24).padStart(2, '0');
    const endMm = String(endMinutes % 60).padStart(2, '0');
    const end = `${appointment.fecha.replace(/-/g, '')}T${endHh}${endMm}00`;
    const params = new URLSearchParams({
      action: 'TEMPLATE',
      text: `${this.specialties(appointment)} — Policlínico Infantil`,
      dates: `${start}/${end}`,
      ctz: 'America/Lima',
      details: `Cita #${appointment.id}${appointment.doctor ? ' con ' + appointment.doctor : ''}. Presentarse 15 min antes con DNI.`,
      location: 'Policlínico Infantil Nuestra Señora del Sagrado Corazón, San Gregorio, Ate, Lima'
    });
    return `https://calendar.google.com/calendar/render?${params.toString()}`;
  }

  clinicOsmUrl(): string {
    return 'https://www.google.com/maps/search/?api=1&query=-12.02867,-76.90480';
  }
  clinicMapsUrl(): string {
    return this.clinicOsmUrl();
  }

  downloadTicketPdf(citaId: number): void {
    if (!this.integracionesApi) { this.printTicket(); return; }
    this.integracionesApi.descargarTicketPdf(citaId).subscribe({
      next: blob => {
        const url = URL.createObjectURL(blob);
        const a = document.createElement('a');
        a.href = url;
        a.download = `ticket-cita-${citaId}.pdf`;
        a.click();
        URL.revokeObjectURL(url);
      },
      error: () => { this.errorMessage = 'No se pudo descargar el ticket PDF.'; }
    });
  }

  downloadRecetaPdf(recetaId: number): void {
    if (!this.integracionesApi) return;
    this.integracionesApi.descargarRecetaPdf(recetaId).subscribe({
      next: blob => {
        const url = URL.createObjectURL(blob);
        const a = document.createElement('a');
        a.href = url;
        a.download = `receta-${recetaId}.pdf`;
        a.click();
        URL.revokeObjectURL(url);
      },
      error: () => { this.errorMessage = 'No se pudo descargar la receta en PDF.'; }
    });
  }

  loadFamily(): void {
    if (!this.integracionesApi) return;
    this.loading = true;
    this.integracionesApi.listarFamiliares().subscribe({
      next: list => { this.familiares = list; this.loading = false; },
      error: () => { this.loading = false; }
    });
  }

  addFamilyMember(): void {
    if (!this.integracionesApi || this.saving) return;
    const dni = this.familiarForm.dni.replace(/\D/g, '').slice(0, 8);
    if (dni.length !== 8 || !this.familiarForm.nombres.trim() || !this.familiarForm.apellidos.trim()) {
      this.errorMessage = 'Completa DNI de 8 dígitos, nombres y apellidos del familiar.';
      return;
    }
    this.saving = true;
    this.errorMessage = '';
    this.integracionesApi.agregarFamiliar({
      dni,
      nombres: this.familiarForm.nombres.trim(),
      apellidos: this.familiarForm.apellidos.trim(),
      parentesco: this.familiarForm.parentesco.trim() || 'Familiar'
    }).subscribe({
      next: () => {
        this.saving = false;
        this.familiarForm = { dni: '', nombres: '', apellidos: '', parentesco: 'Hijo(a) / Menor a cargo' };
        this.successMessage = 'Familiar vinculado correctamente.';
        this.loadFamily();
      },
      error: () => {
        this.saving = false;
        this.errorMessage = 'No se pudo vincular al familiar.';
      }
    });
  }

  removeFamilyMember(id: number): void {
    if (!this.integracionesApi) return;
    this.integracionesApi.eliminarFamiliar(id).subscribe({
      next: () => this.loadFamily()
    });
  }

  printTicket(): void {
    window.print();
  }

  askFaq(topic: 'reservar' | 'reprogramar' | 'ubicacion' | 'pagos'): void {
    const prompts: Record<typeof topic, { q: string; a: string }> = {
      reservar: {
        q: '¿Cómo reservo una cita?',
        a: 'Ingresa a "Reservar cita" desde el menú lateral, elige Consulta médica o Servicio complementario, selecciona el profesional, fecha y horario disponible.'
      },
      reprogramar: {
        q: '¿Cómo puedo reprogramar o cancelar mi cita?',
        a: 'En "Mis citas", abre tu cita reservada y elige "Reprogramar" o "Cancelar". Puedes hacerlo hasta 2 horas antes del horario programado.'
      },
      ubicacion: {
        q: '¿Dónde está ubicado el policlínico y cuál es el horario?',
        a: 'Estamos en la esquina de Av. Alfonso Ugarte con Av. La Esperanza, San Gregorio, Ate (Diócesis de Chosica). Atendemos de lunes a sábado de 8:00 a. m. a 8:00 p. m.'
      },
      pagos: {
        q: '¿Cómo realizo el pago de mi cita?',
        a: 'Luego de reservar, puedes completar el pago desde la vista de pago de tu cita o en ventanilla de recepción el día de tu atención.'
      }
    };
    const item = prompts[topic];
    this.helpMessages.push({ sender: 'user', text: item.q });
    this.helpMessages.push({ sender: 'bot', text: item.a, source: 'Preguntas frecuentes SIGESMED' });
  }

  sendHelpMessage(): void {
    const q = this.helpInput.trim();
    if (!q) return;
    this.helpMessages.push({ sender: 'user', text: q });
    this.helpInput = '';
    if (this.integracionesApi) {
      this.integracionesApi.consultarAsistente(q).subscribe({
        next: res => {
          this.helpMessages.push({ sender: 'bot', text: (res.respuesta ?? '').replace(/\*\*/g, ''), source: res.fuente });
        },
        error: () => {
          this.helpMessages.push({
            sender: 'bot',
            text: 'Atendemos de lunes a sábado de 8:00 a. m. a 8:00 p. m. en San Gregorio, Ate. Central: (01) 351-6775.',
            source: 'FAQ SIGESMED'
          });
        }
      });
      return;
    }
    this.helpMessages.push({
      sender: 'bot',
      text: 'Atendemos de lunes a sábado de 8:00 a. m. a 8:00 p. m. en San Gregorio, Ate. Central: (01) 351-6775.',
      source: 'FAQ SIGESMED'
    });
  }

  private loadAppointmentForReschedule(): void {
    if (!Number.isSafeInteger(this.appointmentId) || this.appointmentId <= 0) {
      this.errorMessage = 'La cita indicada no es válida.';
      return;
    }
    this.loading = true;
    this.appointmentApi.appointment(this.appointmentId).subscribe({
      next: appointment => {
        this.appointment = appointment;
        this.rescheduleDate = this.tomorrow();
        this.loading = false;
        this.loadSlots();
      },
      error: error => { this.errorMessage = this.messageFrom(error, 'No se pudo consultar la cita.'); this.loading = false; }
    });
  }

  loadSlots(): void {
    if (!this.appointment || !this.rescheduleDate) return;
    if (!isValidIsoDate(this.rescheduleDate) || this.rescheduleDate < this.minDate) {
      this.slots = [];
      this.selectedSlotId = '';
      this.errorMessage = 'Elige una fecha futura para reprogramar la cita.';
      return;
    }
    this.loading = true;
    this.errorMessage = '';
    const request = this.appointment.servicioId
      ? this.appointmentApi.serviceSlots(this.appointment.servicioId, this.rescheduleDate)
      : this.appointment.doctorId
        ? this.appointmentApi.slots(this.appointment.doctorId, this.rescheduleDate)
        : null;
    if (!request) {
      this.loading = false;
      this.errorMessage = 'Esta cita no tiene un servicio o profesional asociado para reprogramarla.';
      return;
    }
    request.subscribe({
      next: slots => { this.slots = slots; this.selectedSlotId = ''; this.loading = false; },
      error: error => { this.slots = []; this.errorMessage = this.messageFrom(error, 'No se pudieron cargar los horarios.'); this.loading = false; }
    });
  }

  reschedule(): void {
    if (!this.appointment || !this.selectedSlotId || this.saving) return;
    if (!isValidIsoDate(this.rescheduleDate) || this.rescheduleDate < this.minDate || !Number.isSafeInteger(Number(this.selectedSlotId))
        || Number(this.selectedSlotId) <= 0) {
      this.errorMessage = 'Selecciona una fecha futura y un horario disponible.';
      return;
    }
    this.saving = true;
    this.errorMessage = '';
    this.successMessage = '';
    this.workspaceApi.rescheduleMyAppointment(this.appointment.id, Number(this.selectedSlotId)).subscribe({
      next: () => { this.successMessage = 'La cita se reprogramó.'; this.saving = false; },
      error: error => { this.errorMessage = this.messageFrom(error, 'No se pudo reprogramar la cita.'); this.saving = false; }
    });
  }

  specialties(appointment: Appointment): string { return appointment.servicio ?? appointment.especialidades.join(', '); }
  get nextAppointmentSummary(): string {
    const first = this.appointments[0];
    if (!first) return 'Sin citas programadas';
    return `${first.fecha} · ${first.hora.slice(0, 5)}`;
  }

  get notifications(): PortalNotification[] {
    const items: PortalNotification[] = [];
    if (this.nextAppointment) {
      items.push({
        id: `patient-next-${this.nextAppointment.id}`,
        title: `Próxima cita: ${this.specialties(this.nextAppointment)}`,
        detail: `${this.nextAppointment.fecha} · ${this.nextAppointment.hora.slice(0, 5)} (llega 15 min antes)`,
        link: `/paciente/citas/${this.nextAppointment.id}`,
        tone: 'emerald'
      });
    } else if (this.appointmentsLoaded) {
      items.push({
        id: 'patient-no-active',
        title: 'Sin citas activas programadas',
        detail: 'Consulta horarios disponibles para agendar tu próxima atención.',
        link: '/paciente/disponibilidad',
        tone: 'gold'
      });
    }
    if (this.recetas.length) {
      items.push({
        id: `patient-recetas-${this.recetas.length}`,
        title: `${this.recetas.length} receta(s) médica(s) disponible(s)`,
        detail: 'Descarga tus recetas en PDF con código QR desde Historial.',
        link: '/paciente/historial',
        tone: 'emerald'
      });
    }
    items.push({
      id: 'patient-expired-info',
      title: 'Citas pasadas vencidas',
      detail: 'Las atenciones cuya hora ya venció se mueven automáticamente al Historial.',
      link: '/paciente/historial',
      tone: 'gold'
    });
    return items;
  }

  private syncNotifScope(dni?: string | null): void {
    const targetScope = `paciente_${dni || this.fallbackDni || 'anon'}`;
    if (targetScope !== this.notifScopeKey) {
      this.notifScopeKey = targetScope;
      this.readNotifIds = loadReadNotificationIds(this.notifScopeKey);
    }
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

  logout(): void {
    this.auth.logout().subscribe({
      next: () => this.router.navigate(['/login']),
      error: () => this.router.navigate(['/login'])
    });
  }

  statusLabel(status: string): string {
    const labels: Record<string, string> = {
      RESERVADA: 'Reservada', CONFIRMADA: 'Confirmada', ATENDIDA: 'Atendida',
      CANCELADA: 'Cancelada', NO_ASISTIO: 'No asistió (perdida)'
    };
    return labels[status] ?? status;
  }

  private tomorrow(): string {
    const value = new Date();
    value.setDate(value.getDate() + 1);
    return this.localDate(value);
  }

  private localDate(value: Date): string {
    return `${value.getFullYear()}-${String(value.getMonth() + 1).padStart(2, '0')}-${String(value.getDate()).padStart(2, '0')}`;
  }

  private messageFrom(error: unknown, fallback: string): string {
    const err = error as { status?: number; error?: { message?: string } };
    if (err?.status === 0) {
      return 'No se pudo conectar con el servidor. Verifica tu conexión a internet o que el sistema esté disponible.';
    }
    if (err?.status === 401) {
      return 'Tu sesión ha expirado. Por favor, vuelve a iniciar sesión.';
    }
    if (err?.status === 403) {
      return 'Acceso denegado: no tienes permisos para realizar esta operación.';
    }
    if (err?.status === 409) {
      return err.error?.message || 'Existe un conflicto con la información enviada (el horario ya no está disponible).';
    }
    return err?.error?.message ?? fallback;
  }
}
