import { TestBed } from '@angular/core/testing';
import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { environment } from '../../../environments/environment';
import { csrfInterceptor } from './csrf.interceptor';

describe('csrfInterceptor', () => {
  let http: HttpClient;
  let httpMock: HttpTestingController;
  const baseUrl = environment.apiBaseUrl;

  beforeEach(() => {
    document.cookie = 'XSRF-TOKEN=; expires=Thu, 01 Jan 1970 00:00:00 UTC; path=/;';
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withInterceptors([csrfInterceptor])),
        provideHttpClientTesting()
      ]
    });
    http = TestBed.inject(HttpClient);
    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    httpMock.verify();
    document.cookie = 'XSRF-TOKEN=; expires=Thu, 01 Jan 1970 00:00:00 UTC; path=/;';
  });

  it('no pide /csrf en GET y adjunta withCredentials', () => {
    http.get(`${baseUrl}/especialidades`).subscribe();
    const req = httpMock.expectOne(`${baseUrl}/especialidades`);
    expect(req.request.withCredentials).toBeTrue();
    expect(req.request.headers.has('X-XSRF-TOKEN')).toBeFalse();
    req.flush([]);
  });

  it('obtiene /csrf e inyecta cabecera X-XSRF-TOKEN en POST, y falla si no hay cookie', () => {
    document.cookie = 'XSRF-TOKEN=token-csrf-demo%2B1; path=/;';
    let done = false;
    http.post(`${baseUrl}/doctor/recetas`, { citaId: 1 }).subscribe(() => (done = true));

    const reqCsrf = httpMock.expectOne(`${baseUrl}/csrf`);
    expect(reqCsrf.request.method).toBe('GET');
    expect(reqCsrf.request.withCredentials).toBeTrue();
    reqCsrf.flush(null);

    const reqPost = httpMock.expectOne(`${baseUrl}/doctor/recetas`);
    expect(reqPost.request.headers.get('X-XSRF-TOKEN')).toBe('token-csrf-demo+1');
    expect(reqPost.request.withCredentials).toBeTrue();
    reqPost.flush({ id: 10 });
    expect(done).toBeTrue();

    // Sin cookie -> rechaza sin emitir el DELETE
    document.cookie = 'XSRF-TOKEN=; expires=Thu, 01 Jan 1970 00:00:00 UTC; path=/;';
    let errMsg = '';
    http.delete(`${baseUrl}/pacientes/familiares/1`).subscribe({ error: err => (errMsg = String(err.message)) });
    httpMock.expectOne(`${baseUrl}/csrf`).flush(null);
    httpMock.expectNone(`${baseUrl}/pacientes/familiares/1`);
    expect(errMsg).toContain('CSRF');
  });
});
