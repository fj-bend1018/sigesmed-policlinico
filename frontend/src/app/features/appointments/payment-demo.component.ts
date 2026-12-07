import { CommonModule } from '@angular/common';
import { ChangeDetectorRef, Component, OnDestroy, OnInit } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { Appointment, AppointmentApiService } from '../../core/appointments/appointment-api.service';
import { IntegracionesApiService, PaymentConfiguration, PaymentResult } from '../../core/integrations/integraciones-api.service';

type PaymentMethod = 'CARD' | 'CARD_FREE' | 'YAPE' | 'PLIN';
type FreeCardField = 'number' | 'expiry' | 'cvv' | 'name';
type MpFieldName = 'cardNumber' | 'expirationDate' | 'securityCode';
type SecureCardField = 'cardNumber' | 'expirationDate' | 'securityCode';

interface MpFieldValidityEvent {
  field?: string;
  errorMessages?: Array<{ cause?: string; message?: string }>;
}

interface MpCardNumberSettings { length: number; validation: string; }
interface MpSecurityCodeSettings { mode: string; length: number; }

interface MpField {
  mount(target: string): void;
  unmount(): void;
  update(properties: { settings?: MpCardNumberSettings | MpSecurityCodeSettings; invalid?: boolean }): void;
  on(event: 'binChange', callback: (data: { bin?: string }) => void): void;
  on(event: 'validityChange', callback: (data: MpFieldValidityEvent) => void): void;
  on(event: 'error', callback: (data: { field?: string; error?: string }) => void): void;
}

interface MpPaymentMethod {
  id: string;
  name?: string;
  issuer?: { name?: string };
  settings?: Array<{
    card_number?: MpCardNumberSettings;
    security_code?: MpSecurityCodeSettings;
  }>;
}

interface MercadoPagoInstance {
  fields: {
    create(name: MpFieldName, options: {
      placeholder: string;
      style?: Record<string, string>;
      mode?: 'short' | 'full';
    }): MpField;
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
  cardFieldValidity: Record<SecureCardField, boolean> = {
    cardNumber: false,
    expirationDate: false,
    securityCode: false
  };
  cardFieldErrors: Record<SecureCardField, string> = {
    cardNumber: '',
    expirationDate: '',
    securityCode: ''
  };
  cardNumberLength: number | null = null;
  securityCodeLength: number | null = null;
  cardSettingsReady = false;
  yapePhone = '';
  yapeCode = '';
  cardholderName = '';
  // Tarjeta crédito/débito de la pasarela interna: estos datos nunca salen del navegador.
  freeCardName = '';
  freeCardNumber = '';
  freeCardExpiry = '';
  freeCardCvv = '';
  private freeCardTouched: Record<FreeCardField, boolean> = { number: false, expiry: false, cvv: false, name: false };
  private appointmentId = 0;
  private sdkPromise: Promise<void> | null = null;
  private mp: MercadoPagoInstance | null = null;
  private mpFields: MpField[] = [];
  private mountingFields = false;
  private cardMethodRequest = 0;
  private idempotencyKey = this.newIdempotencyKey();

  constructor(
    private readonly route: ActivatedRoute,
    private readonly router: Router,
    private readonly api: AppointmentApiService,
    private readonly integrations: IntegracionesApiService,
    private readonly changeDetector: ChangeDetectorRef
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
        this.freeCardName = appointment.paciente ?? '';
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

  ngOnDestroy(): void { this.stopStatusPolling(); this.unmountCardFields(); }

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

  get cardFieldsValid(): boolean {
    return this.cardSettingsReady
      && Object.values(this.cardFieldValidity).every(Boolean);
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
      const expirationField = this.mp.fields.create('expirationDate', { placeholder: 'MM/AA', style: secureFieldStyle, mode: 'short' });
      const securityField = this.mp.fields.create('securityCode', { placeholder: 'Código de seguridad', style: secureFieldStyle });
      numberField.mount('mp-card-number');
      expirationField.mount('mp-card-expiry');
      securityField.mount('mp-card-security');
      this.mpFields = [numberField, expirationField, securityField];
      numberField.on('binChange', data => void this.detectCardMethod(data.bin ?? ''));
      this.bindCardFieldEvents('cardNumber', numberField);
      this.bindCardFieldEvents('expirationDate', expirationField);
      this.bindCardFieldEvents('securityCode', securityField);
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
    const requestId = ++this.cardMethodRequest;
    this.cardNetwork = '';
    this.cardPaymentMethodId = '';
    this.cardIssuer = '';
    this.cardNumberLength = null;
    this.securityCodeLength = null;
    this.cardSettingsReady = false;
    this.cardFieldValidity.cardNumber = false;
    this.cardFieldValidity.securityCode = false;
    this.cardFieldErrors.cardNumber = '';
    this.cardFieldErrors.securityCode = '';
    this.changeDetector.markForCheck();
    if (!this.mp || bin.length < 6) return;
    try {
      const methods = await this.mp.getPaymentMethods({ bin });
      if (requestId !== this.cardMethodRequest || !this.mp) return;
      const method = methods.results?.[0];
      const settings = method?.settings?.[0];
      const providerNumberSettings = settings?.card_number;
      // Mercado Pago informa 19 dígitos para algunos BIN Visa, pero sus tarjetas reales y de
      // prueba usan 16. Se fija el largo estándar por marca para no rechazar tarjetas válidas.
      const standardLength = this.standardCardLength(method?.id);
      const numberSettings = providerNumberSettings && standardLength
        ? { ...providerNumberSettings, length: standardLength }
        : providerNumberSettings;
      const securitySettings = settings?.security_code;
      if (method && numberSettings && securitySettings && this.mpFields.length === 3) {
        this.cardNumberLength = numberSettings.length;
        this.securityCodeLength = securitySettings.length;
        this.mpFields[0].update({ settings: numberSettings });
        this.mpFields[2].update({ settings: securitySettings });
        this.cardNetwork = method.name || method.id;
        this.cardPaymentMethodId = method.id;
        this.cardIssuer = method.issuer?.name || '';
        this.cardSettingsReady = true;
      } else {
        this.cardFieldErrors.cardNumber = 'No se pudo validar el formato de esta tarjeta.';
      }
    } catch {
      if (requestId !== this.cardMethodRequest) return;
      this.cardNetwork = '';
      this.cardPaymentMethodId = '';
      this.cardIssuer = '';
      this.cardSettingsReady = false;
      this.cardFieldErrors.cardNumber = 'No se pudo verificar el formato de la tarjeta. Inténtalo nuevamente.';
    }
    this.changeDetector.markForCheck();
  }

  private standardCardLength(methodId?: string): number | null {
    switch ((methodId ?? '').toLowerCase()) {
      case 'visa':
      case 'debvisa':
      case 'master':
      case 'debmaster':
        return 16;
      case 'amex':
        return 15;
      case 'diners':
        return 14;
      default:
        return null;
    }
  }

  private bindCardFieldEvents(name: SecureCardField, field: MpField): void {
    field.on('validityChange', event => {
      const errors = event.errorMessages ?? [];
      this.cardFieldValidity[name] = errors.length === 0;
      this.cardFieldErrors[name] = errors.length === 0 ? '' : this.cardFieldErrorMessage(name, errors);
      field.update({ invalid: errors.length > 0 });
      this.changeDetector.markForCheck();
    });
    field.on('error', () => {
      this.cardFieldValidity[name] = false;
      this.cardFieldErrors[name] = this.cardFieldErrorMessage(name, []);
      field.update({ invalid: true });
      this.changeDetector.markForCheck();
    });
  }

  private cardFieldErrorMessage(
    name: SecureCardField,
    errors: Array<{ cause?: string; message?: string }>
  ): string {
    const details = errors.map(error => ({
      cause: (error.cause ?? '').toLowerCase(),
      message: (error.message ?? '').toLowerCase()
    }));
    const hasCause = (value: string) => details.some(error => error.cause.includes(value));
    const hasMessage = (value: string) => details.some(error => error.message.includes(value));
    const isLengthError = hasCause('length') || hasMessage('length');

    if (name === 'cardNumber') {
      if (isLengthError && this.cardNumberLength) {
        return `El número de esta tarjeta debe tener ${this.cardNumberLength} dígitos.`;
      }
      if (hasCause('type') || hasMessage('number')) return 'Ingresa solo los dígitos de la tarjeta.';
      if (hasCause('value') || hasMessage('luhn')) return 'El número de tarjeta no es válido.';
      return 'Revisa el número de tarjeta.';
    }

    if (name === 'expirationDate') {
      if (hasMessage('month') || hasMessage('1 to 12')) return 'El mes debe estar entre 01 y 12.';
      if (isLengthError) return 'Usa el formato MM/AA, con dos dígitos para el año.';
      if (hasMessage('year') || hasMessage('greater')) return 'Ingresa un vencimiento vigente en formato MM/AA.';
      return 'Verifica el vencimiento en formato MM/AA.';
    }

    if (isLengthError) {
      const length = this.securityCodeLength;
      return length ? `El código de seguridad debe tener ${length} dígitos.` : 'El código de seguridad no tiene la longitud correcta.';
    }
    if (hasCause('type') || hasMessage('number')) return 'Ingresa solo los dígitos del código de seguridad.';
    return 'Revisa el código de seguridad.';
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
    this.cardSettingsReady = false;
    this.cardNumberLength = null;
    this.securityCodeLength = null;
    this.cardFieldValidity = { cardNumber: false, expirationDate: false, securityCode: false };
    this.cardFieldErrors = { cardNumber: '', expirationDate: '', securityCode: '' };
    this.cardMethodRequest++;
    this.changeDetector.markForCheck();
  }

  async submitCard(): Promise<void> {
    if (this.busy || !this.appointment || !this.paymentConfig?.tarjetaDisponible || !this.mp) {
      this.formMessage = 'El pago con tarjeta no está disponible en este momento.';
      return;
    }
    const dni = (this.appointment.pacienteDni ?? '').trim();
    const email = (this.appointment.correoPaciente ?? '').trim();
    const cardholderName = this.cardholderName.trim();
    if (!/^\d{8}$/.test(dni) || !/^\S+@\S+\.\S+$/.test(email)) {
      this.formMessage = 'Completa o actualiza los datos personales de tu cuenta antes de continuar.';
      return;
    }
    if (cardholderName.length < 3) {
      this.formMessage = 'Ingresa el nombre del titular tal como figura en la tarjeta.';
      return;
    }
    if (!this.cardPaymentMethodId || !this.cardFieldsValid) {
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
      } else if (result.estado === 'APROBADO') {
        this.refreshAppointment();
      } else if (result.paymentId) {
        this.startStatusPolling();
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
    this.integrations.registrarPagoInterno(method, {
      citaId: this.appointment.id,
      ...(method === 'YAPE' ? { celular: this.yapePhone, codigoOperacion: this.yapeCode } : {})
    }, this.idempotencyKey).subscribe({
      next: result => {
        this.yapeCode = '';
        this.finishInternalPayment(result);
      },
      error: () => {
        this.formMessage = 'No se pudo registrar el pago. Revisa los datos e inténtalo nuevamente.';
        this.yapeCode = '';
        this.busy = false;
        this.changeDetector.markForCheck();
      }
    });
  }

  // ---- Tarjeta crédito/débito (pasarela interna) -------------------------------------------

  get freeCardBrand(): string {
    switch (this.freeCardNumber.charAt(0)) {
      case '4': return 'VISA';
      case '5': return 'MASTERCARD';
      case '3': return 'AMEX';
      default: return '';
    }
  }

  get freeCardNumberDisplay(): string { return this.freeCardNumber.replace(/(\d{4})(?=\d)/g, '$1 '); }

  get freeCardErrors(): Record<FreeCardField, string> {
    const touched = this.freeCardTouched;
    return {
      number: touched.number && !this.freeCardNumberValid ? 'El número de tarjeta debe tener 16 dígitos.' : '',
      expiry: touched.expiry && !this.freeCardExpiryValid ? 'Ingresa un vencimiento vigente en formato MM/AA.' : '',
      cvv: touched.cvv && !this.freeCardCvvValid ? 'El código de seguridad debe tener 3 dígitos.' : '',
      name: touched.name && !this.freeCardNameValid ? 'Ingresa el nombre del titular.' : ''
    };
  }

  get freeCardValid(): boolean {
    return this.freeCardNumberValid && this.freeCardExpiryValid && this.freeCardCvvValid && this.freeCardNameValid;
  }

  private get freeCardNumberValid(): boolean { return /^\d{16}$/.test(this.freeCardNumber); }

  private get freeCardCvvValid(): boolean { return /^\d{3}$/.test(this.freeCardCvv); }

  private get freeCardNameValid(): boolean { return this.freeCardName.trim().length >= 3; }

  private get freeCardExpiryValid(): boolean {
    const match = /^(0[1-9]|1[0-2])\/(\d{2})$/.exec(this.freeCardExpiry);
    if (!match) return false;
    const month = Number(match[1]);
    const year = Number(match[2]);
    const now = new Date();
    const currentYear = now.getFullYear() % 100;
    return year > currentYear || (year === currentYear && month >= now.getMonth() + 1);
  }

  onFreeCardNumber(event: Event): void {
    const input = event.target as HTMLInputElement;
    this.freeCardNumber = this.limitDigits(input.value, 16);
    input.value = this.freeCardNumberDisplay;
  }

  onFreeCardExpiry(event: Event): void {
    const input = event.target as HTMLInputElement;
    const digits = this.limitDigits(input.value, 4);
    this.freeCardExpiry = digits.length > 2 ? `${digits.slice(0, 2)}/${digits.slice(2)}` : digits;
    input.value = this.freeCardExpiry;
  }

  onFreeCardCvv(event: Event): void {
    const input = event.target as HTMLInputElement;
    this.freeCardCvv = this.limitDigits(input.value, 3);
    input.value = this.freeCardCvv;
  }

  touchFreeCard(field: FreeCardField): void { this.freeCardTouched[field] = true; }

  submitFreeCard(): void {
    if (this.busy || !this.appointment || this.paymentResult) return;
    this.freeCardTouched = { number: true, expiry: true, cvv: true, name: true };
    if (!this.freeCardValid) {
      this.formMessage = 'Revisa los datos de la tarjeta para continuar.';
      return;
    }
    this.busy = true;
    this.formMessage = '';
    // Solo viaja la cita: ni el número, ni el vencimiento, ni el código de seguridad llegan al servidor.
    this.integrations.registrarPagoInterno('TARJETA', { citaId: this.appointment.id }, this.idempotencyKey).subscribe({
      next: result => {
        this.freeCardNumber = '';
        this.freeCardExpiry = '';
        this.freeCardCvv = '';
        this.finishInternalPayment(result);
      },
      error: () => {
        this.formMessage = 'No se pudo registrar el pago. Revisa los datos e inténtalo nuevamente.';
        this.busy = false;
        this.changeDetector.markForCheck();
      }
    });
  }

  private finishInternalPayment(result: PaymentResult): void {
    this.paymentResult = result;
    this.paymentStatusMessage = result.mensaje;
    this.busy = false;
    if (result.estado === 'APROBADO') this.refreshAppointment();
    this.changeDetector.markForCheck();
  }

  private refreshAppointment(): void {
    this.api.appointment(this.appointmentId).subscribe({
      next: appointment => { this.appointment = appointment; this.changeDetector.markForCheck(); }
    });
  }

  private statusPollTimer: ReturnType<typeof setInterval> | null = null;
  private statusPollAttempts = 0;

  private startStatusPolling(): void {
    this.stopStatusPolling();
    this.statusPollAttempts = 0;
    this.statusPollTimer = setInterval(() => {
      this.statusPollAttempts += 1;
      if (this.statusPollAttempts > 20 || this.paymentResult?.estado === 'APROBADO') {
        this.stopStatusPolling();
        return;
      }
      this.consultarEstadoPago(true);
    }, 4000);
  }

  private stopStatusPolling(): void {
    if (this.statusPollTimer) { clearInterval(this.statusPollTimer); this.statusPollTimer = null; }
  }

  consultarEstadoPago(silent = false): void {
    const paymentId = this.paymentResult?.paymentId;
    if (!paymentId || this.busy) return;
    if (!silent) this.busy = true;
    this.integrations.verificarPagoMp(paymentId).subscribe({
      next: result => {
        if (this.paymentResult) this.paymentResult = { ...this.paymentResult, estado: result.estado };
        if (result.estado === 'APROBADO') {
          this.stopStatusPolling();
          this.paymentStatusMessage = 'Pago aprobado. Tu cita ya está confirmada.';
          this.api.appointment(this.appointmentId).subscribe({ next: appointment => { this.appointment = appointment; } });
        } else if (!silent) {
          this.paymentStatusMessage = 'El pago sigue pendiente de confirmación. Puedes volver a consultar en unos segundos.';
        }
        this.busy = false;
        this.changeDetector.markForCheck();
      },
      error: (error: { status?: number }) => {
        if (!silent) {
          this.paymentStatusMessage = error?.status === 404
            ? 'Aún no recibimos la confirmación del proveedor. Vuelve a consultar en unos segundos.'
            : 'No se pudo consultar el estado del pago en este momento.';
        }
        this.busy = false;
        this.changeDetector.markForCheck();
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
