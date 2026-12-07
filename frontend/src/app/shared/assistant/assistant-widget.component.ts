import { CommonModule } from '@angular/common';
import { AfterViewChecked, Component, ElementRef, ViewChild } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { AuthService } from '../../core/auth/auth.service';
import { AuthSession } from '../../core/auth/auth.models';
import { IntegracionesApiService } from '../../core/integrations/integraciones-api.service';

interface ChatMessage { sender: 'user' | 'bot'; text: string; source?: string; }
interface Suggestion { label: string; question: string; }

const GUEST_SUGGESTIONS: Suggestion[] = [
  { label: 'Horarios de atención', question: '¿Cuál es el horario de atención?' },
  { label: 'Especialidades', question: '¿Qué especialidades atienden?' },
  { label: 'Ubicación', question: '¿Dónde están ubicados?' }
];
const PATIENT_SUGGESTIONS: Suggestion[] = [
  { label: 'Mi próxima cita', question: '¿Cuál es mi próxima cita?' },
  { label: 'Horarios de atención', question: '¿Cuál es el horario de atención?' },
  { label: 'Especialidades', question: '¿Qué especialidades atienden?' }
];
const OTHER_SUGGESTIONS: Suggestion[] = GUEST_SUGGESTIONS;
const FALLBACK = 'Atendemos de lunes a sábado de 8:00 a. m. a 8:00 p. m. en San Gregorio, Ate. Central: (01) 351-6775.';

@Component({
  selector: 'app-assistant-widget',
  imports: [CommonModule, FormsModule, RouterLink],
  templateUrl: './assistant-widget.component.html',
  styleUrl: './assistant-widget.component.scss'
})
export class AssistantWidgetComponent implements AfterViewChecked {
  @ViewChild('log') private log?: ElementRef<HTMLElement>;
  open = false;
  loading = false;
  input = '';
  session: AuthSession | null;
  messages: ChatMessage[] = [];
  private scrollPending = false;

  constructor(private readonly auth: AuthService, private readonly api: IntegracionesApiService) {
    this.session = auth.currentSession();
    auth.session$.subscribe(session => {
      if ((session?.usuarioId ?? null) !== (this.session?.usuarioId ?? null)) this.messages = [];
      this.session = session;
      if (this.messages.length === 0) this.greet();
    });
    this.greet();
  }

  get isGuest(): boolean { return !this.session; }

  get firstName(): string {
    const name = (this.session?.nombre ?? '').trim();
    return name ? name.split(/\s+/)[0] : '';
  }

  get suggestions(): Suggestion[] {
    if (this.isGuest) return GUEST_SUGGESTIONS;
    return this.session?.rol === 'PACIENTE' ? PATIENT_SUGGESTIONS : OTHER_SUGGESTIONS;
  }

  toggle(): void {
    this.open = !this.open;
    this.scrollPending = true;
  }

  close(): void { this.open = false; }

  ask(question: string): void {
    const q = question.trim();
    if (!q || this.loading) return;
    this.messages.push({ sender: 'user', text: q });
    this.input = '';
    this.loading = true;
    this.scrollPending = true;
    const request = this.isGuest ? this.api.consultarAsistentePublico(q) : this.api.consultarAsistente(q);
    request.subscribe({
      next: res => this.reply((res.respuesta ?? '').replace(/\*\*/g, ''), res.fuente),
      error: () => this.reply(FALLBACK, 'FAQ SIGESMED')
    });
  }

  send(): void { this.ask(this.input); }

  ngAfterViewChecked(): void {
    if (!this.scrollPending || !this.log) return;
    this.scrollPending = false;
    const el = this.log.nativeElement;
    el.scrollTop = el.scrollHeight;
  }

  private reply(text: string, source?: string): void {
    this.messages.push({ sender: 'bot', text, source });
    this.loading = false;
    this.scrollPending = true;
  }

  private greet(): void {
    const text = this.isGuest
      ? 'Hola, soy el asistente del policlínico. Puedo contarte los horarios de atención, las especialidades y la ubicación. Para reservar y ver tus citas necesitas una cuenta.'
      : this.session?.rol === 'PACIENTE'
        ? `Hola${this.firstName ? ', ' + this.firstName : ''}. Puedo ayudarte con tus próximas citas, horarios y especialidades.`
        : `Hola${this.firstName ? ', ' + this.firstName : ''}. Puedo contarte los horarios, especialidades y la ubicación del policlínico.`;
    this.messages = [{ sender: 'bot', text }];
  }
}
