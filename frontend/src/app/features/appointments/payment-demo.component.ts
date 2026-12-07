import { CommonModule } from '@angular/common';
import { Component, OnDestroy, OnInit } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { Appointment, AppointmentApiService } from '../../core/appointments/appointment-api.service';
import { IntegracionesApiService, PaymentConfiguration, PaymentResult } from '../../core/integrations/integraciones-api.service';

type PaymentMethod = 'CARD' | 'YAPE' | 'PLIN';
type MpFieldName = 'cardNumber' | 'expirationDate' | 'securityCode';

interface MpField {
  mount(target: string): void;
  unmount(): void;
  on(event: 'binChange', callback: (data: { bin?: string }) => void): void;
}

interface MpPaymentMethod {
  id: string;
  name?: string;
  issuer?: { name?: string };
}

interface MercadoPagoInstance {
  fields: {
    create(name: MpFieldName, options: { placeholder: string; style: Record<string, string> }): MpField;
    createCardToken(data: { cardholderName: string; identificationType: string; identificationNumber: string }): Promise<{ id: string }>;
  };
  getPaymentMethods(options: { bin: string }): Promise<{ results?: MpPaymentMethod[] }>;
}

interface MercadoPagoConstructor {
  new (publicKey: string, options: { locale: string }): MercadoPagoInstance;
}

declare global {
  interface Window { MercadoPago?: MercadoPagoConstructor; }
}

@Component({
  selector: 'app-payment-demo',
  imports: [CommonModule, FormsModule, RouterLink],
  templateUrl: './payment-demo.component.html',
  styleUrl: './payment-demo.component.scss'
})
export class PaymentDemoComponent implements OnInit, OnDestroy {
  appointment: Appointment | null = null;
  paymentConfig: PaymentConfiguration | null = null;
  loading = true;
  loadError = false;
  selectedMethod: PaymentMethod = 'CARD';
  busy = false;
  formMessage = '';
  paymentResult: PaymentResult | null = null;
  paymentStatusMessage = '';
  cardNetwork = '';
  cardPaymentMethodId = '';
  cardIssuer = '';
  yapePhone = '';
  yapeCode = '';
  cardholderName = '';
  private appointmentId = 0;
  private sdkPromise: Promise<void> | null = null;
  private mp: MercadoPagoInstance | null = null;
  private mpFields: MpField[] = [];
  private mountingFields = false;
  private idempotencyKey = this.newIdempotencyKey();

  constructor(
    private readonly route: ActivatedRoute,
    private readonly router: Router,
    private readonly api: AppointmentApiService,
    private readonly integrations: IntegracionesApiService
  ) { }

  ngOnInit(): void {
    this.appointmentId = Number(this.route.snapshot.paramMap.get('id'));
    if (!Number.isSafeInteger(this.appointmentId) || this.appointmentId <= 0) {
      this.loading = false;
      this.loadError = true;
      return;
    }
    this.api.appointment(this.appointmentId).subscribe({
      next: appointment => {
        this.appointment = appointment;
        this.cardholderName = appointment.paciente ?? '';
        this.loading = false;
        this.integrations.configuracionPago(appointment.id).subscribe({
          next: config => {
            this.paymentConfig = config;
            if (this.selectedMethod === 'CARD' && config.tarjetaDisponible) {
              setTimeout(() => void this.mountCardFields(), 0);
            }
          },
          error: () => { this.paymentStatusMessage = 'No se pudo cargar la configuración de pago.'; }
        });
      },
      error: () => { this.loading = false; this.loadError = true; }
    });
  }

  ngOnDestroy(): void { this.unmountCardFields(); }

  selectMethod(method: PaymentMethod): void {
    if (this.selectedMethod === 'CARD' && method !== 'CARD') this.unmountCardFields();
    this.selectedMethod = method;
    this.formMessage = '';
    this.paymentResult = null;
    this.paymentStatusMessage = '';
    this.idempotencyKey = this.newIdempotencyKey();
    if (method === 'CARD' && this.paymentConfig?.tarjetaDisponible) {
      setTimeout(() => void this.mountCardFields(), 0);
    }
  }

  private async mountCardFields(): Promise<void> {
    if (this.mountingFields || this.mpFields.length || !this.paymentConfig?.tarjetaDisponible) return;
    const targets = ['mp-card-number', 'mp-card-expiry', 'mp-card-security'];
    if (!targets.every(id => document.getElementById(id))) return;
    this.mountingFields = true;
    try {
      await this.loadMercadoPagoSdk();
      if (!window.MercadoPago || !this.paymentConfig?.publicKey) throw new Error('SDK no disponible');
      this.mp = new window.MercadoPago(this.paymentConfig.publicKey, { locale: 'es-PE' });
      const secureFieldStyle = {
        height: '44px',
        width: '100%',
        padding: '0',
        fontFamily: 'Plus Jakarta Sans, sans-serif',
        fontSize: '14px',
        color: '#13251b',
        placeholderColor: '#718076'
      };
      const numberField = this.mp.fields.create('cardNumber', { placeholder: 'Número de tarjeta', style: secureFieldStyle });
      const expirationField = this.mp.fields.create('expirationDate', { placeholder: 'MM/AA', style: secureFieldStyle });
      const securityField = this.mp.fields.create('securityCode', { placeholder: 'Código de seguridad', style: secureFieldStyle });
      numberField.mount('mp-card-number');
      expirationField.mount('mp-card-expiry');
      securityField.mount('mp-card-security');
      this.mpFields = [numberField, expirationField, securityField];
      numberField.on('binChange', data => void this.detectCardMethod(data.bin ?? ''));
    } catch {
      this.paymentStatusMessage = 'No se pudieron preparar los campos de tarjeta. Intenta nuevamente más tarde.';
      this.mp = null;
    } finally {
      this.mountingFields = false;
    }
  }

  private loadMercadoPagoSdk(): Promise<void> {
    if (window.MercadoPago) return Promise.resolve();
    if (this.sdkPromise) return this.sdkPromise;
    this.sdkPromise = new Promise<void>((resolve, reject) => {
      let script = document.querySelector<HTMLScriptElement>('script[data-sigesmed-mp="true"]');
      if (!script) {
        script = document.createElement('script');
        script.src = 'https://sdk.mercadopago.com/js/v2';
        script.async = true;
        script.dataset['sigesmedMp'] = 'true';
        document.head.appendChild(script);
      }
      script.addEventListener('load', () => window.MercadoPago ? resolve() : reject(new Error('SDK inválido')), { once: true });
      script.addEventListener('error', () => reject(new Error('SDK no disponible')), { once: true });
      if (window.MercadoPago) resolve();
    });
    return this.sdkPromise;
  }

  private async detectCardMethod(bin: string): Promise<void> {
    this.cardNetwork = '';
    this.cardPaymentMethodId = '';
    this.cardIssuer = '';
    if (!this.mp || bin.length < 6) return;
    try {
      const methods = await this.mp.getPaymentMethods({ bin });
      const method = methods.results?.[0];
      if (method) {
        this.cardNetwork = method.name || method.id;
        this.cardPaymentMethodId = method.id;
        this.cardIssuer = method.issuer?.name || '';
      }
    } catch {
      this.cardNetwork = '';
      this.cardIssuer = '';
    }
  }

  private unmountCardFields(): void {
    for (const field of this.mpFields) {
      try { field.unmount(); } catch { /* el SDK ya pudo retirar el iframe al cambiar la vista */ }
    }
    this.mpFields = [];
    this.mp = null;
    this.cardNetwork = '';
    this.cardPaymentMethodId = '';
    this.cardIssuer = '';
  }

  async submitCard(): Promise<void> {
    if (this.busy || !this.appointment || !this.paymentConfig?.tarjetaDisponible || !this.mp) {
      this.formMessage = 'El pago con tarjeta no está disponible en este momento.';
      return;
    }
    const dni = (this.appointment.pacienteDni ?? '').trim();
    const email = (this.appointment.correoPaciente ?? '').trim();
    const cardholderName = this.cardholderName.trim();
    if (!/^\d{8}$/.test(dni) || !/^\S+@\S+\.\S+$/.test(email) || cardholderName.length < 3) {
      this.formMessage = 'Completa o actualiza los datos personales de tu cuenta antes de continuar.';
      return;
    }
    if (!this.cardPaymentMethodId) {
      this.formMessage = 'Ingresa una tarjeta válida para continuar.';
      return;
    }
    this.busy = true;
    this.formMessage = '';
    try {
      const token = await this.mp.fields.createCardToken({
        cardholderName,
        identificationType: 'DNI',
        identificationNumber: dni
      });
      const result = await new Promise<PaymentResult>((resolve, reject) => {
        this.integrations.pagarConTarjeta({
          citaId: this.appointment!.id,
          token: token.id,
          paymentMethodId: this.cardPaymentMethodId,
          cuotas: 1
        }, this.idempotencyKey).subscribe({ next: resolve, error: reject });
      });
      this.paymentResult = result;
      this.paymentStatusMessage = result.mensaje;
      this.unmountCardFields();
      if (result.estado === 'RECHAZADO') {
        this.paymentResult = null;
        this.idempotencyKey = this.newIdempotencyKey();
        if (this.paymentConfig?.tarjetaDisponible) setTimeout(() => void this.mountCardFields(), 0);
      }
    } catch {
      this.formMessage = 'No se pudo procesar el pago. Revisa los datos e inténtalo nuevamente.';
    } finally {
      this.busy = false;
    }
  }

  async submitWallet(): Promise<void> {
    if (!this.appointment || this.busy || this.paymentResult) return;
    if (this.selectedMethod === 'YAPE'
        && (!/^9\d{8}$/.test(this.yapePhone) || !/^\d{6}$/.test(this.yapeCode))) {
      this.formMessage = 'Ingresa un celular de 9 dígitos y un código de operación de 6 dígitos.';
      return;
    }
    this.busy = true;
    this.formMessage = '';
    const method = this.selectedMethod as 'YAPE' | 'PLIN';
    this.integrations.registrarPagoWallet(method, {
      citaId: this.appointment.id,
      ...(method === 'YAPE' ? { celular: this.yapePhone, codigoOperacion: this.yapeCode } : {})
    }, this.idempotencyKey).subscribe({
      next: result => {
        this.paymentResult = result;
        this.paymentStatusMessage = result.mensaje;
        this.yapeCode = '';
        this.busy = false;
      },
      error: () => {
        this.formMessage = 'No se pudo registrar el pago. Revisa los datos e inténtalo nuevamente.';
        this.yapeCode = '';
        this.busy = false;
      }
    });
  }

  consultarEstadoPago(): void {
    const paymentId = this.paymentResult?.paymentId;
    if (!paymentId || this.busy) return;
    this.busy = true;
    this.integrations.verificarPagoMp(paymentId).subscribe({
      next: result => {
        if (this.paymentResult) this.paymentResult = { ...this.paymentResult, estado: result.estado };
        this.paymentStatusMessage = result.estado === 'APROBADO'
          ? 'Pago aprobado. Tu cita ya está confirmada.'
          : 'El pago sigue pendiente de confirmación. Puedes volver a consultar más tarde.';
        if (result.estado === 'APROBADO') {
          this.api.appointment(this.appointmentId).subscribe({ next: appointment => { this.appointment = appointment; } });
        }
        this.busy = false;
      },
      error: () => {
        this.paymentStatusMessage = 'No se pudo consultar el estado del pago en este momento.';
        this.busy = false;
      }
    });
  }

  limitDigits(value: string, max: number): string { return value.replace(/\D/g, '').slice(0, max); }

  goToPatientDashboard(): void { this.router.navigate(['/paciente/citas']); }

  get attentionName(): string {
    return this.appointment?.servicio ?? this.appointment?.especialidades?.join(', ') ?? 'Atención médica';
  }

  get providerName(): string { return this.appointment?.doctor ?? 'Servicio complementario'; }

  private newIdempotencyKey(): string {
    if (globalThis.crypto?.randomUUID) return globalThis.crypto.randomUUID();
    const bytes = new Uint8Array(16);
    globalThis.crypto.getRandomValues(bytes);
    bytes[6] = (bytes[6] & 0x0f) | 0x40;
    bytes[8] = (bytes[8] & 0x3f) | 0x80;
    const hex = [...bytes].map(value => value.toString(16).padStart(2, '0')).join('');
    return `${hex.slice(0, 8)}-${hex.slice(8, 12)}-${hex.slice(12, 16)}-${hex.slice(16, 20)}-${hex.slice(20)}`;
  }
}
