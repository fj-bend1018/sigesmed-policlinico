import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, Router, convertToParamMap, provideRouter } from '@angular/router';
import { of, throwError } from 'rxjs';
import { Appointment, AppointmentApiService } from '../../core/appointments/appointment-api.service';
import { IntegracionesApiService } from '../../core/integrations/integraciones-api.service';
import { PaymentDemoComponent } from './payment-demo.component';

describe('PaymentDemoComponent (Mercado Pago retorno, preferencia y validación)', () => {
  let routeParams: Record<string, string>;
  let queryParams: Record<string, string>;
  let appointmentSpy: jasmine.Spy;
  let crearPrefSpy: jasmine.Spy;
  let verificarMpSpy: jasmine.Spy;

  const sampleCita: Appointment = {
    id: 42,
    horarioId: 10,
    doctorId: 5,
    estado: 'RESERVADA',
    paciente: 'Ana Torres',
    especialidades: ['Pediatría general'],
    doctor: 'Dra. Carmen Salazar',
    fecha: '2026-12-10',
    hora: '09:00:00'
  };

  beforeEach(async () => {
    routeParams = { id: '42' };
    queryParams = {};
    appointmentSpy = jasmine.createSpy('appointment').and.returnValue(of(sampleCita));
    crearPrefSpy = jasmine.createSpy('crearPreferenciaMp').and.returnValue(of({
      configurado: true, preferenceId: 'PREF-42', initPoint: '', sandboxInitPoint: 'https://sandbox.mercadopago.com.pe/checkout/PREF-42', mensaje: 'ok'
    }));
    verificarMpSpy = jasmine.createSpy('verificarPagoMp').and.returnValue(of({
      estado: 'APROBADO', paymentId: 'PAY-12345', citaId: 42, detalle: 'approved'
    }));

    await TestBed.configureTestingModule({
      imports: [PaymentDemoComponent],
      providers: [
        provideRouter([]),
        {
          provide: ActivatedRoute,
          useValue: {
            get snapshot() {
              return {
                paramMap: convertToParamMap(routeParams),
                queryParamMap: convertToParamMap(queryParams)
              };
            }
          }
        },
        { provide: AppointmentApiService, useValue: { appointment: appointmentSpy } },
        {
          provide: IntegracionesApiService,
          useValue: { crearPreferenciaMp: crearPrefSpy, verificarPagoMp: verificarMpSpy }
        }
      ]
    }).compileComponents();
  });

  it('marca error cuando el ID de cita es inválido o falla la carga', () => {
    routeParams = { id: '0' };
    const fBad = TestBed.createComponent(PaymentDemoComponent);
    fBad.componentInstance.ngOnInit();
    expect(fBad.componentInstance.loadError).toBeTrue();
    expect(appointmentSpy).not.toHaveBeenCalled();

    routeParams = { id: '42' };
    appointmentSpy.and.returnValue(throwError(() => new Error('404')));
    const fErr = TestBed.createComponent(PaymentDemoComponent);
    fErr.componentInstance.ngOnInit();
    expect(fErr.componentInstance.loadError).toBeTrue();
  });

  it('en retorno de Mercado Pago verifica payment_id y recarga la cita si queda APROBADO', () => {
    queryParams = { payment_id: 'PAY-12345' };
    const confirmedCita = { ...sampleCita, estado: 'CONFIRMADA' as const };
    appointmentSpy.and.returnValues(of(sampleCita), of(confirmedCita));

    const fixture = TestBed.createComponent(PaymentDemoComponent);
    const comp = fixture.componentInstance;
    comp.ngOnInit();

    expect(verificarMpSpy).toHaveBeenCalledWith('PAY-12345');
    expect(comp.mpStatusMessage).toContain('Verificación Mercado Pago (PAY-12345): APROBADO');
    expect(appointmentSpy).toHaveBeenCalledTimes(2);
    expect(comp.appointment?.estado).toBe('CONFIRMADA');
  });

  it('inicia checkout Mercado Pago priorizando initPoint y usando sandboxInitPoint como respaldo sin aprobar pagos localmente', () => {
    const fixture = TestBed.createComponent(PaymentDemoComponent);
    const comp = fixture.componentInstance;
    comp.ngOnInit();
    const navExtSpy = spyOn(comp as unknown as { navigateExternal: (u: string) => void }, 'navigateExternal');

    // Solo sandboxInitPoint -> fallback a sandboxInitPoint
    comp.iniciarCheckoutMercadoPago();
    expect(crearPrefSpy).toHaveBeenCalledWith(42, 40);
    expect(navExtSpy).toHaveBeenCalledWith('https://sandbox.mercadopago.com.pe/checkout/PREF-42');

    // Ambos presentes -> prioriza initPoint (sandbox_init_point obsoleto para cuentas test_user)
    crearPrefSpy.and.returnValue(of({
      configurado: true,
      preferenceId: 'PREF-42',
      initPoint: 'https://www.mercadopago.com.pe/checkout/v1/redirect?pref_id=PREF-42',
      sandboxInitPoint: 'https://sandbox.mercadopago.com.pe/checkout/PREF-42',
      mensaje: 'ok'
    }));
    comp.iniciarCheckoutMercadoPago();
    expect(navExtSpy).toHaveBeenCalledWith('https://www.mercadopago.com.pe/checkout/v1/redirect?pref_id=PREF-42');

    // No configurado -> muestra mensaje
    crearPrefSpy.and.returnValue(of({ configurado: false, preferenceId: '', initPoint: '', sandboxInitPoint: '', mensaje: 'Sin token' }));
    comp.iniciarCheckoutMercadoPago();
    expect(comp.mpStatusMessage).toBe('Sin token');

    // Error -> muestra mensaje genérico limpio
    crearPrefSpy.and.returnValue(throwError(() => new Error('fail')));
    comp.iniciarCheckoutMercadoPago();
    expect(comp.mpStatusMessage).toContain('No se pudo iniciar la preferencia');
  });

  it('detecta redes de tarjeta y limpia datos tras simulación visual', () => {
    const fixture = TestBed.createComponent(PaymentDemoComponent);
    const comp = fixture.componentInstance;
    const router = TestBed.inject(Router);
    const navSpy = spyOn(router, 'navigate').and.resolveTo(true);

    comp.ngOnInit();
    comp.updateCardNumber('4111222233334444');
    expect(comp.cardNetwork).toBe('Visa');
    comp.updateCardNumber('5200111122223333');
    expect(comp.cardNetwork).toBe('Mastercard');
    comp.updateCardNumber('371234567890123');
    expect(comp.cardNetwork).toBe('American Express');
    expect(comp.cardLength).toBe(15);

    comp.updateCardNumber('4111111111111111');
    comp.cardHolder = 'Ana Torres';
    comp.formatExpiry('1228');
    comp.cvv = comp.limitDigits('123a', 3);
    expect(comp.canSimulate).toBeTrue();

    comp.simulatePayment();
    expect(comp.simulationComplete).toBeTrue();
    expect(comp.cardNumber).toBe('');
    expect(comp.cvv).toBe('');
    expect(verificarMpSpy).not.toHaveBeenCalled();

    comp.selectMethod('YAPE');
    comp.yapePhone = '987654321';
    comp.yapeCode = '123456';
    expect(comp.canSimulate).toBeTrue();
    comp.goToPatientDashboard();
    expect(navSpy).toHaveBeenCalledWith(['/paciente/citas']);
    comp.ngOnDestroy();
  });
});
