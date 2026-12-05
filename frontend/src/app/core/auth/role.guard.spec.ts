import { TestBed } from '@angular/core/testing';
import { ActivatedRouteSnapshot, Router, RouterStateSnapshot, UrlTree, provideRouter } from '@angular/router';
import { AuthService } from './auth.service';
import { roleGuard } from './role.guard';

describe('roleGuard', () => {
  let router: Router;
  let sessionMock: { rol: string; portal: string } | null;

  beforeEach(() => {
    sessionMock = null;
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        {
          provide: AuthService,
          useValue: { currentSession: () => sessionMock }
        }
      ]
    });
    router = TestBed.inject(Router);
  });

  it('redirige a /login con returnUrl cuando no existe sesión activa', () => {
    const route = { data: { roles: ['PACIENTE'] } } as unknown as ActivatedRouteSnapshot;
    const state = { url: '/paciente/familia' } as RouterStateSnapshot;

    const result = TestBed.runInInjectionContext(() => roleGuard(route, state));
    expect(result instanceof UrlTree).toBeTrue();
    expect(router.serializeUrl(result as UrlTree)).toBe('/login?returnUrl=%2Fpaciente%2Ffamilia');
  });

  it('permite acceso si el rol coincide y redirige a su portal si el rol es distinto', () => {
    sessionMock = { rol: 'DOCTOR', portal: 'doctor' };
    const doctorRoute = { data: { roles: ['DOCTOR'] } } as unknown as ActivatedRouteSnapshot;
    const adminRoute = { data: { roles: ['ADMINISTRADOR'] } } as unknown as ActivatedRouteSnapshot;
    const state = { url: '/administrador/farmacia' } as RouterStateSnapshot;

    expect(TestBed.runInInjectionContext(() => roleGuard(doctorRoute, state))).toBeTrue();

    const redirected = TestBed.runInInjectionContext(() => roleGuard(adminRoute, state));
    expect(redirected instanceof UrlTree).toBeTrue();
    expect(router.serializeUrl(redirected as UrlTree)).toBe('/doctor');
  });
});
