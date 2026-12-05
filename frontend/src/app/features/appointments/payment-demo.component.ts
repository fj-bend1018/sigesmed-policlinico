import { CommonModule } from '@angular/common';
import { Component, OnDestroy, OnInit } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { Optional } from '@angular/core';
import { Appointment, AppointmentApiService } from '../../core/appointments/appointment-api.service';
import { IntegracionesApiService } from '../../core/integrations/integraciones-api.service';

type PaymentMethod = 'CARD' | 'YAPE' | 'PLIN';

@Component({
    selector: 'app-payment-demo',
    imports: [CommonModule, FormsModule, RouterLink],
    templateUrl: './payment-demo.component.html',
    styleUrl: './payment-demo.component.scss'
})
export class PaymentDemoComponent implements OnInit, OnDestroy {
  appointment: Appointment | null = null;
  loading = true;
  loadError = false;
  selectedMethod: PaymentMethod = 'CARD';
  cardNumber = '';
  cardHolder = '';
  expiry = '';
  cvv = '';
  yapePhone = '';
  yapeCode = '';
  simulationComplete = false;
  formMessage = '';
  mpLoading = false;
  mpStatusMessage = '';
  private appointmentId = 0;
  private redirectTimer: ReturnType<typeof setTimeout> | null = null;

  constructor(
    private readonly route: ActivatedRoute,
    private readonly router: Router,
    private readonly api: AppointmentApiService,
    @Optional() private readonly integracionesApi: IntegracionesApiService
  ) { }

  iniciarCheckoutMercadoPago(): void {
    if (!this.integracionesApi || !this.appointment || this.mpLoading) return;
    this.mpLoading = true;
    this.mpStatusMessage = '';
    const monto = this.appointment.servicio ? 35 : 40;
    this.integracionesApi.crearPreferenciaMp(this.appointment.id, monto).subscribe({
      next: res => {
        this.mpLoading = false;
        const target = res.sandboxInitPoint || res.initPoint;
        if (res.configurado && target) {
          this.navigateExternal(target);
        } else {
          this.mpStatusMessage = res.mensaje;
        }
      },
      error: () => {
        this.mpLoading = false;
        this.mpStatusMessage = 'No se pudo iniciar la preferencia con Mercado Pago Sandbox.';
      }
    });
  }

  ngOnDestroy(): void {
    if (this.redirectTimer !== null) clearTimeout(this.redirectTimer);
  }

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
        this.loading = false;
        const paymentId = this.route.snapshot.queryParamMap.get('payment_id') || this.route.snapshot.queryParamMap.get('collection_id');
        if (paymentId && this.integracionesApi) {
          this.integracionesApi.verificarPagoMp(paymentId).subscribe({
            next: v => {
              this.mpStatusMessage = `Verificación Mercado Pago (${v.paymentId}): ${v.estado}`;
              if (v.estado === 'APROBADO') {
                this.api.appointment(this.appointmentId).subscribe({
                  next: updated => { this.appointment = updated; },
                  error: () => {}
                });
              }
            },
            error: () => {
              this.mpStatusMessage = 'No se pudo verificar el estado del pago en Mercado Pago.';
            }
          });
        }
      },
      error: () => { this.loading = false; this.loadError = true; }
    });
  }

  protected navigateExternal(url: string): void {
    window.location.href = url;
  }

  get cardNetwork(): string {
    const digits = this.cardNumber.replace(/\D/g, '');
    if (digits.startsWith('4')) return 'Visa';
    if (/^5[1-5]/.test(digits)) return 'Mastercard';
    if (digits.length >= 4) {
      const prefix = Number(digits.slice(0, 4));
      if (prefix >= 2221 && prefix <= 2720) return 'Mastercard';
    }
    if (/^3[47]/.test(digits)) return 'American Express';
    if (/^(30[0-5]|36|38|39)/.test(digits)) return 'Diners Club';
    return '';
  }

  get cardLength(): number { return this.cardNetwork === 'American Express' ? 15 : 16; }

  get cardReady(): boolean {
    const digits = this.cardNumber.replace(/\D/g, '');
    return Boolean(this.cardNetwork) && digits.length === this.cardLength
      && this.cardHolder.trim().length >= 2
      && /^(0[1-9]|1[0-2])\/\d{2}$/.test(this.expiry)
      && /^\d{3}$/.test(this.cvv);
  }

  get yapeReady(): boolean {
    return /^\d{9}$/.test(this.yapePhone) && /^\d{6}$/.test(this.yapeCode);
  }

  get canSimulate(): boolean {
    if (this.simulationComplete) return false;
    if (this.selectedMethod === 'CARD') return this.cardReady;
    if (this.selectedMethod === 'YAPE') return this.yapeReady;
    return true;
  }

  selectMethod(method: PaymentMethod): void {
    this.selectedMethod = method;
    this.formMessage = '';
    this.simulationComplete = false;
  }

  updateCardNumber(value: string): void {
    const digits = value.replace(/\D/g, '').slice(0, 16);
    this.cardNumber = digits.replace(/(.{4})/g, '$1 ').trim();
  }

  limitDigits(value: string, max: number): string {
    return value.replace(/\D/g, '').slice(0, max);
  }

  formatExpiry(value: string): void {
    const digits = value.replace(/\D/g, '').slice(0, 4);
    this.expiry = digits.length > 2 ? `${digits.slice(0, 2)}/${digits.slice(2)}` : digits;
  }

  simulatePayment(): void {
    if (!this.canSimulate) {
      this.formMessage = this.selectedMethod === 'CARD'
        ? 'Completa los datos ficticios y verifica que la tarjeta de prueba sea Visa, Mastercard, American Express o Diners Club.'
        : 'Completa el celular y el código ficticios de seis dígitos para simular Yape.';
      return;
    }
    this.formMessage = '';
    this.simulationComplete = true;
    // Limpiar inmediatamente datos confidenciales de prueba de la memoria del navegador
    this.cardNumber = '';
    this.cardHolder = '';
    this.expiry = '';
    this.cvv = '';
    this.yapeCode = '';
    if (this.redirectTimer !== null) clearTimeout(this.redirectTimer);
    this.redirectTimer = setTimeout(() => this.goToPatientDashboard(), 4000);
  }

  goToPatientDashboard(): void {
    if (this.redirectTimer !== null) {
      clearTimeout(this.redirectTimer);
      this.redirectTimer = null;
    }
    this.router.navigate(['/paciente/citas']);
  }

  get attentionName(): string {
    return this.appointment?.servicio ?? this.appointment?.especialidades?.join(', ') ?? 'Atención médica';
  }

  get providerName(): string {
    return this.appointment?.doctor ?? 'Servicio complementario';
  }
}
