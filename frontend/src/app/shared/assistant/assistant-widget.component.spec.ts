import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { BehaviorSubject, of, throwError } from 'rxjs';
import { AuthService } from '../../core/auth/auth.service';
import { AuthSession } from '../../core/auth/auth.models';
import { IntegracionesApiService } from '../../core/integrations/integraciones-api.service';
import { AssistantWidgetComponent } from './assistant-widget.component';

describe('AssistantWidgetComponent', () => {
  let fixture: ComponentFixture<AssistantWidgetComponent>;
  let session$: BehaviorSubject<AuthSession | null>;
  let api: jasmine.SpyObj<IntegracionesApiService>;

  const paciente: AuthSession = { usuarioId: 7, dni: '70000001', rol: 'PACIENTE', portal: '/paciente', nombre: 'Ana Torres' };

  function create(session: AuthSession | null): AssistantWidgetComponent {
    session$ = new BehaviorSubject<AuthSession | null>(session);
    api = jasmine.createSpyObj<IntegracionesApiService>('IntegracionesApiService', ['consultarAsistente', 'consultarAsistentePublico']);
    api.consultarAsistente.and.returnValue(of({ respuesta: 'Tus próximas citas: 09/12/2026', fuente: 'Tu cuenta SIGESMED', geminiActivo: false }));
    api.consultarAsistentePublico.and.returnValue(of({ respuesta: 'Atendemos de lunes a sábado.', fuente: 'FAQ SIGESMED', geminiActivo: false }));
    TestBed.configureTestingModule({
      imports: [AssistantWidgetComponent],
      providers: [
        provideRouter([]),
        { provide: AuthService, useValue: { currentSession: () => session$.value, session$: session$.asObservable() } },
        { provide: IntegracionesApiService, useValue: api }
      ]
    });
    fixture = TestBed.createComponent(AssistantWidgetComponent);
    fixture.detectChanges();
    return fixture.componentInstance;
  }

  it('muestra el robot flotante cerrado y abre el panel al pulsarlo', () => {
    create(null);
    const el: HTMLElement = fixture.nativeElement;
    expect(el.querySelector('.assistant-fab')).toBeTruthy();
    expect(el.querySelector('.assistant-panel')).toBeNull();
    (el.querySelector('.assistant-fab') as HTMLButtonElement).click();
    fixture.detectChanges();
    expect(el.querySelector('.assistant-panel')).toBeTruthy();
  });

  it('visitante: usa el endpoint público y ofrece crear cuenta o iniciar sesión', () => {
    const cmp = create(null);
    cmp.toggle();
    fixture.detectChanges();
    const el: HTMLElement = fixture.nativeElement;
    expect(el.querySelector('.assistant-panel__guest')?.textContent).toContain('Crear cuenta');
    expect(el.querySelector('.assistant-panel__guest')?.textContent).toContain('Iniciar sesión');
    expect(cmp.suggestions.map(s => s.label)).not.toContain('Mi próxima cita');
    cmp.ask('¿Horario?');
    expect(api.consultarAsistentePublico).toHaveBeenCalledWith('¿Horario?');
    expect(api.consultarAsistente).not.toHaveBeenCalled();
    expect(cmp.messages.at(-1)?.text).toContain('lunes a sábado');
  });

  it('paciente con sesión: usa el endpoint autenticado y ofrece "Mi próxima cita"', () => {
    const cmp = create(paciente);
    cmp.toggle();
    fixture.detectChanges();
    const el: HTMLElement = fixture.nativeElement;
    expect(el.querySelector('.assistant-panel__guest')).toBeNull();
    expect(cmp.messages[0].text).toContain('Ana');
    expect(cmp.suggestions.map(s => s.label)).toContain('Mi próxima cita');
    cmp.ask('¿Cuál es mi próxima cita?');
    expect(api.consultarAsistente).toHaveBeenCalled();
    expect(api.consultarAsistentePublico).not.toHaveBeenCalled();
    expect(cmp.messages.at(-1)?.source).toBe('Tu cuenta SIGESMED');
  });

  it('si el servicio falla responde con la información de atención y no deja el chat bloqueado', () => {
    const cmp = create(null);
    api.consultarAsistentePublico.and.returnValue(throwError(() => new Error('x')));
    cmp.ask('hola');
    expect(cmp.loading).toBeFalse();
    expect(cmp.messages.at(-1)?.text).toContain('8:00 a. m.');
  });

  it('reinicia la conversación al cambiar de usuario y no envía mensajes vacíos', () => {
    const cmp = create(null);
    cmp.ask('   ');
    expect(api.consultarAsistentePublico).not.toHaveBeenCalled();
    cmp.ask('hola');
    expect(cmp.messages.length).toBeGreaterThan(1);
    session$.next(paciente);
    expect(cmp.messages.length).toBe(1);
    expect(cmp.isGuest).toBeFalse();
  });
});
