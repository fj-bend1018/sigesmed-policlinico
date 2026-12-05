import { TestBed } from '@angular/core/testing';
import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Router, provideRouter } from '@angular/router';
import { apiErrorInterceptor } from './api-error.interceptor';
import { ErrorMessageService } from './error-message.service';
import { AuthService } from '../auth/auth.service';

describe('apiErrorInterceptor', () => {
  let http: HttpClient;
  let httpMock: HttpTestingController;
  let errors: ErrorMessageService;
  let clearSpy: jasmine.Spy;
  let navSpy: jasmine.Spy;
  let routerUrl = '/paciente/citas';

  beforeEach(() => {
    routerUrl = '/paciente/citas';
    clearSpy = jasmine.createSpy('clearSession');
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        provideHttpClient(withInterceptors([apiErrorInterceptor])),
        provideHttpClientTesting(),
        { provide: AuthService, useValue: { clearSession: clearSpy } }
      ]
    });
    http = TestBed.inject(HttpClient);
    httpMock = TestBed.inject(HttpTestingController);
    errors = TestBed.inject(ErrorMessageService);
    const router = TestBed.inject(Router);
    spyOnProperty(router, 'url', 'get').and.callFake(() => routerUrl);
    navSpy = spyOn(router, 'navigate').and.resolveTo(true);
  });

  afterEach(() => {
    httpMock.verify();
  });

  it('mapea 401 expirado cerrando sesión y redirigiendo a /login, pero ignora /integraciones/dni/ y bloqueos', () => {
    let latest: string | null = null;
    errors.message$.subscribe(m => (latest = m));

    // 401 expirado en endpoint privado -> clearSession + /login
    http.get('/api/v1/pacientes/familiares').subscribe({ error: () => {} });
    httpMock.expectOne('/api/v1/pacientes/familiares').flush({}, { status: 401, statusText: 'Unauthorized' });
    expect(clearSpy).toHaveBeenCalledTimes(1);
    expect(navSpy).toHaveBeenCalledWith(['/login']);
    expect(latest).toContain('sesión ha expirado');

    clearSpy.calls.reset();
    navSpy.calls.reset();

    // 401 en DNI o cuenta bloqueada no redirige fuera de formulario
    http.get('/api/v1/integraciones/dni/70000001').subscribe({ error: () => {} });
    httpMock.expectOne('/api/v1/integraciones/dni/70000001').flush({}, { status: 401, statusText: 'Unauthorized' });
    expect(clearSpy).not.toHaveBeenCalled();

    http.post('/api/v1/auth/login', {}).subscribe({ error: () => {} });
    httpMock.expectOne('/api/v1/auth/login').flush({ message: 'Cuenta bloqueada' }, { status: 401, statusText: 'Unauthorized' });
    expect(latest).toContain('bloqueada temporalmente');

    http.post('/api/v1/auth/login', {}).subscribe({ error: () => {} });
    httpMock.expectOne('/api/v1/auth/login').flush({ message: 'Credenciales inválidas' }, { status: 401, statusText: 'Unauthorized' });
    expect(latest).toContain('contraseña incorrectos');
  });

  it('publica mensajes amigables para red caída (0), 400, 403, 404, 409 y 500', () => {
    const messages: string[] = [];
    errors.message$.subscribe(m => { if (m) messages.push(m); });

    http.get('/api/net').subscribe({ error: () => {} });
    httpMock.expectOne('/api/net').error(new ProgressEvent('error'));

    http.get('/api/403').subscribe({ error: () => {} });
    httpMock.expectOne('/api/403').flush({}, { status: 403, statusText: 'Forbidden' });

    http.get('/api/409').subscribe({ error: () => {} });
    httpMock.expectOne('/api/409').flush({}, { status: 409, statusText: 'Conflict' });

    http.get('/api/404').subscribe({ error: () => {} });
    httpMock.expectOne('/api/404').flush({}, { status: 404, statusText: 'Not Found' });

    http.get('/api/400').subscribe({ error: () => {} });
    httpMock.expectOne('/api/400').flush({}, { status: 400, statusText: 'Bad Request' });

    http.get('/api/500').subscribe({ error: () => {} });
    httpMock.expectOne('/api/500').flush({ message: 'java.lang.NullPointerException' }, { status: 500, statusText: 'Server Error' });

    expect(messages[0]).toContain('No se pudo conectar');
    expect(messages[1]).toContain('Acceso denegado');
    expect(messages[2]).toContain('conflicto');
    expect(messages[3]).toContain('no fue encontrado');
    expect(messages[4]).toContain('no son válidos');
    expect(messages[5]).toContain('inconveniente temporal');
    expect(messages[5]).not.toContain('NullPointerException');

    errors.clear();
  });
});
