import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { environment } from '../../../environments/environment';
import { AuthService } from './auth.service';
import { AuthSession } from './auth.models';

describe('AuthService', () => {
  let service: AuthService;
  let httpMock: HttpTestingController;
  const baseUrl = environment.apiBaseUrl;
  const storageKey = 'sigesmed.session';

  beforeEach(() => {
    localStorage.clear();
    sessionStorage.clear();
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()]
    });
    service = TestBed.inject(AuthService);
    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    httpMock.verify();
    localStorage.clear();
    sessionStorage.clear();
  });

  it('guarda sesión al hacer login y la limpia en logout / clearSession', () => {
    const fakeSession: AuthSession = { usuarioId: 1, dni: '70000001', rol: 'PACIENTE', portal: 'paciente', nombre: 'Ana' };
    expect(service.currentSession()).toBeNull();

    service.login('70000001', 'Clave123').subscribe(s => expect(s.rol).toBe('PACIENTE'));
    const reqLogin = httpMock.expectOne(`${baseUrl}/auth/login`);
    expect(reqLogin.request.method).toBe('POST');
    reqLogin.flush(fakeSession);

    expect(service.currentSession()?.dni).toBe('70000001');
    expect(localStorage.getItem(storageKey)).toContain('PACIENTE');

    service.logout().subscribe();
    const reqOut = httpMock.expectOne(`${baseUrl}/auth/logout`);
    expect(reqOut.request.method).toBe('POST');
    reqOut.flush(null);

    expect(service.currentSession()).toBeNull();
    expect(localStorage.getItem(storageKey)).toBeNull();
  });

  it('envía registro, recuperación y restablecimiento e ignora JSON corrupto en storage', () => {
    service.register({ dni: '71112222' }).subscribe(r => expect(r.mensaje).toBe('OK'));
    httpMock.expectOne(`${baseUrl}/auth/registro`).flush({ mensaje: 'OK' });

    service.recover('ana@test.pe').subscribe(r => expect(r.mensaje).toBe('Enviado'));
    httpMock.expectOne(`${baseUrl}/auth/recuperar`).flush({ mensaje: 'Enviado' });

    service.reset('tok123', 'ClaveNueva1').subscribe(r => expect(r.mensaje).toBe('Listo'));
    httpMock.expectOne(`${baseUrl}/auth/restablecer`).flush({ mensaje: 'Listo' });

    localStorage.setItem(storageKey, '{json-roto');
    const restored = (service as unknown as { readSession(): AuthSession | null }).readSession();
    expect(restored).toBeNull();

    localStorage.setItem(storageKey, JSON.stringify({ usuarioId: 9, dni: '1', rol: 'INVALIDO', portal: 'x', nombre: 'X' }));
    expect((service as unknown as { readSession(): AuthSession | null }).readSession()).toBeNull();
  });
});
