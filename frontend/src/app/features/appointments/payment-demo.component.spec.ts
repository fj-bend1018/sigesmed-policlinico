import { registerLocaleData } from '@angular/common';
import localeEs from '@angular/common/locales/es';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, Router, convertToParamMap, provideRouter } from '@angular/router';
import { of, throwError } from 'rxjs';
import { Appointment, AppointmentApiService } from '../../core/appointments/appointment-api.service';
import { IntegracionesApiService, PaymentConfiguration, PaymentResult } from '../../core/integrations/integraciones-api.service';
import { PaymentDemoComponent } from './payment-demo.component';

registerLocaleData(localeEs);

describe('PaymentDemoComponent', () => {
  let routeParams: Record<string, string>;
  let appointmentSpy: jasmine.Spy;
  let configSpy: jasmine.Spy;
  let cardPaymentSpy: jasmine.Spy;
  let walletPaymentSpy: jasmine.Spy;
  let verifyPaymentSpy: jasmine.Spy;

  const sampleAppointment: Appointment = {
    id: 42,
    horarioId: 10,
    doctorId: 5,
    estado: 'RESERVADA',
    paciente: 'Ana Torres',
    pacienteDni: '70000001',
    correoPaciente: 'ana@example.test',
    especialidades: ['Pediatría general'],
    doctor: 'Dra. Carmen Salazar',
    fecha: '2026-12-10',
    hora: '09:00:00'
  };
  const paymentConfig: PaymentConfiguration = { tarjetaDisponible: false, publicKey: '', monto: 40 };
  const approvedInternalResult: PaymentResult = {
    estado: 'APROBADO', paymentId: null, citaId: 42, monto: 40,
    mensaje: 'Pago registrado. Tu cita ya está confirmada.'
  };

  beforeEach(async () => {
    routeParams = { id: '42' };
    appointmentSpy = jasmine.createSpy('appointment').and.returnValue(of(sampleAppointment));
    configSpy = jasmine.createSpy('configuracionPago').and.returnValue(of(paymentConfig));
    cardPaymentSpy = jasmine.createSpy('pagarConTarjeta').and.returnValue(of({
      estado: 'PENDIENTE_WEBHOOK', paymentId: 'PAY-42', citaId: 42, monto: 40,
      mensaje: 'Pago enviado. La cita se confirmará cuando recibamos la notificación del proveedor.'
    }));
    walletPaymentSpy = jasmine.createSpy('registrarPagoInterno').and.returnValue(of(approvedInternalResult));
    verifyPaymentSpy = jasmine.createSpy('verificarPagoMp').and.returnValue(of({
      estado: 'PENDIENTE', paymentId: 'PAY-42', citaId: 42, detalle: 'pending'
    }));

    await TestBed.configureTestingModule({
      imports: [PaymentDemoComponent],
      providers: [
        provideRouter([]),
        {
          provide: ActivatedRoute,
          useValue: {
            get snapshot() { return { paramMap: convertToParamMap(routeParams) }; }
          }
        },
        { provide: AppointmentApiService, useValue: { appointment: appointmentSpy } },
        {
          provide: IntegracionesApiService,
          useValue: {
            configuracionPago: configSpy,
            pagarConTarjeta: cardPaymentSpy,
            registrarPagoInterno: walletPaymentSpy,
            verificarPagoMp: verifyPaymentSpy
          }
        }
      ]
    }).compileComponents();
  });

  it('rechaza un identificador de cita inválido y presenta error si no carga', () => {
    routeParams = { id: '0' };
    const invalid = TestBed.createComponent(PaymentDemoComponent);
    invalid.componentInstance.ngOnInit();
    expect(invalid.componentInstance.loadError).toBeTrue();
    expect(appointmentSpy).not.toHaveBeenCalled();

    routeParams = { id: '42' };
    appointmentSpy.and.returnValue(throwError(() => new Error('not found')));
    const missing = TestBed.createComponent(PaymentDemoComponent);
    missing.componentInstance.ngOnInit();
    expect(missing.componentInstance.loadError).toBeTrue();
  });

  it('usa campos de Mercado Pago y solo envía token y metadatos de la solicitud al backend', async () => {
    const fixture = TestBed.createComponent(PaymentDemoComponent);
    const component = fixture.componentInstance;
    component.ngOnInit();
    component.appointment = sampleAppointment;
    component.cardholderName = 'APRO';
    component.paymentConfig = { tarjetaDisponible: true, publicKey: 'public-key-visible', monto: 40 };
    component.cardPaymentMethodId = 'visa';
    component.cardSettingsReady = true;
    component.cardFieldValidity = { cardNumber: true, expirationDate: true, securityCode: true };
    (component as unknown as { mp: unknown }).mp = {
      fields: { createCardToken: async () => ({ id: 'card-token' }) }
    };

    await component.submitCard();

    expect(cardPaymentSpy).toHaveBeenCalledTimes(1);
    const sent = cardPaymentSpy.calls.mostRecent().args[0] as Record<string, unknown>;
    expect(sent).toEqual({ citaId: 42, token: 'card-token', paymentMethodId: 'visa', cuotas: 1 });
    expect(Object.keys(sent)).not.toContain('cardNumber');
    expect(Object.keys(sent)).not.toContain('expirationDate');
    expect(Object.keys(sent)).not.toContain('securityCode');
  });

  it('no crea un token mientras algún campo seguro reporte un formato inválido', async () => {
    const fixture = TestBed.createComponent(PaymentDemoComponent);
    const component = fixture.componentInstance;
    component.ngOnInit();
    component.appointment = sampleAppointment;
    component.cardholderName = 'APRO';
    component.paymentConfig = { tarjetaDisponible: true, publicKey: 'public-key-visible', monto: 40 };
    component.cardPaymentMethodId = 'visa';
    component.cardSettingsReady = true;
    component.cardFieldValidity = { cardNumber: true, expirationDate: false, securityCode: true };
    const createCardToken = jasmine.createSpy('createCardToken').and.resolveTo({ id: 'card-token' });
    (component as unknown as { mp: unknown }).mp = { fields: { createCardToken } };

    await component.submitCard();

    expect(createCardToken).not.toHaveBeenCalled();
    expect(cardPaymentSpy).not.toHaveBeenCalled();
    expect(component.formMessage).toContain('tarjeta válida');
  });

  it('pide el nombre del titular en Mercado Pago antes de crear el token', async () => {
    const fixture = TestBed.createComponent(PaymentDemoComponent);
    const component = fixture.componentInstance;
    component.ngOnInit();
    component.appointment = sampleAppointment;
    component.paymentConfig = { tarjetaDisponible: true, publicKey: 'public-key-visible', monto: 40 };
    component.cardPaymentMethodId = 'visa';
    component.cardSettingsReady = true;
    component.cardFieldValidity = { cardNumber: true, expirationDate: true, securityCode: true };
    const createCardToken = jasmine.createSpy('createCardToken').and.resolveTo({ id: 'card-token' });
    (component as unknown as { mp: unknown }).mp = { fields: { createCardToken } };

    await component.submitCard();

    expect(createCardToken).not.toHaveBeenCalled();
    expect(component.formMessage).toContain('nombre del titular');
  });

  it('confirma el pago con Yape por la pasarela interna, valida los campos y limpia el código tras enviarlo', () => {
    const fixture = TestBed.createComponent(PaymentDemoComponent);
    const component = fixture.componentInstance;
    component.ngOnInit();
    component.selectMethod('YAPE');
    component.yapePhone = '987654321';
    component.yapeCode = '123456';

    component.submitWallet();

    expect(walletPaymentSpy).toHaveBeenCalledWith('YAPE', {
      citaId: 42, celular: '987654321', codigoOperacion: '123456'
    }, jasmine.any(String));
    expect(component.paymentResult?.estado).toBe('APROBADO');
    expect(component.yapeCode).toBe('');
  });

  it('no prellena el titular en Mercado Pago pero sí en la tarjeta de crédito o débito', () => {
    const fixture = TestBed.createComponent(PaymentDemoComponent);
    const component = fixture.componentInstance;
    component.ngOnInit();

    expect(component.cardholderName).toBe('');
    expect(component.freeCardName).toBe('Ana Torres');
  });

  it('valida el formato de la tarjeta libre y solo envía la cita, sin ningún dato de la tarjeta', () => {
    const fixture = TestBed.createComponent(PaymentDemoComponent);
    const component = fixture.componentInstance;
    component.ngOnInit();
    component.selectMethod('CARD_FREE');

    component.freeCardNumber = '1234567890';
    component.freeCardExpiry = '13/30';
    component.freeCardCvv = '12';
    component.submitFreeCard();
    expect(walletPaymentSpy).not.toHaveBeenCalled();
    expect(component.formMessage).toContain('Revisa los datos');

    component.freeCardNumber = '1234567812345678';
    component.freeCardExpiry = '11/89';
    component.freeCardCvv = '123';
    component.submitFreeCard();

    expect(walletPaymentSpy).toHaveBeenCalledTimes(1);
    expect(walletPaymentSpy.calls.mostRecent().args[0]).toBe('TARJETA');
    expect(walletPaymentSpy.calls.mostRecent().args[1]).toEqual({ citaId: 42 });
    expect(component.paymentResult?.estado).toBe('APROBADO');
    expect(component.freeCardNumber).toBe('');
    expect(component.freeCardCvv).toBe('');
  });

  it('rechaza un vencimiento ya pasado en la tarjeta libre', () => {
    const fixture = TestBed.createComponent(PaymentDemoComponent);
    const component = fixture.componentInstance;
    component.ngOnInit();
    component.selectMethod('CARD_FREE');
    component.freeCardNumber = '1234567812345678';
    component.freeCardExpiry = '01/20';
    component.freeCardCvv = '123';

    component.submitFreeCard();

    expect(walletPaymentSpy).not.toHaveBeenCalled();
    expect(component.freeCardErrors.expiry).toContain('MM/AA');
  });

  it('no envía Yape si el celular o el código no cumplen el formato', () => {
    const fixture = TestBed.createComponent(PaymentDemoComponent);
    const component = fixture.componentInstance;
    component.ngOnInit();
    component.selectMethod('YAPE');
    component.yapePhone = '9876543210';
    component.yapeCode = '12345';

    component.submitWallet();

    expect(walletPaymentSpy).not.toHaveBeenCalled();
    expect(component.formMessage).toContain('9 dígitos');
  });

  it('no presenta términos internos del entorno en ninguna opción ni atributo visible del pago', () => {
    const fixture = TestBed.createComponent(PaymentDemoComponent);
    const component = fixture.componentInstance;
    component.ngOnInit();
    fixture.detectChanges();

    const forbidden = [/simulad/i, /simulaci[oó]n/i, /demo/i, /demostraci[oó]n/i, /sandbox/i, /fictici/i, /prueba/i];
    const checkVisibleUi = () => {
      const root = fixture.nativeElement as HTMLElement;
      const nodes: HTMLElement[] = Array.from(root.querySelectorAll('*'));
      const text = fixture.nativeElement.textContent ?? '';
      const attributes = nodes.flatMap(node => Array.from(node.attributes).map((attribute: Attr) => attribute.value)).join(' ');
      for (const pattern of forbidden) {
        expect(`${text} ${attributes}`).not.toMatch(pattern);
      }
    };

    checkVisibleUi();
    component.selectMethod('CARD_FREE');
    fixture.detectChanges();
    checkVisibleUi();
    component.selectMethod('YAPE');
    fixture.detectChanges();
    checkVisibleUi();
    component.selectMethod('PLIN');
    fixture.detectChanges();
    checkVisibleUi();
  });
});
