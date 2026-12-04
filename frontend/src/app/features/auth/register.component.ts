import { CommonModule } from '@angular/common';
import { Component, OnInit, Optional } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { AuthService } from '../../core/auth/auth.service';
import { ErrorMessageService } from '../../core/http/error-message.service';
import { IntegracionesApiService } from '../../core/integrations/integraciones-api.service';
import { GenderChoice, genderFromReniec, saveUserAvatar } from '../../core/utils/user-avatar';

@Component({
  standalone: true,
  selector: 'app-register',
  imports: [CommonModule, ReactiveFormsModule, RouterLink],
  templateUrl: './register.component.html'
})
export class RegisterComponent implements OnInit {
  readonly today = this.localDate(new Date());
  readonly latestBirthDate = this.localDate(this.previousDay());
  readonly form = new FormGroup({
    nombre: new FormControl('', { nonNullable: true, validators: [Validators.required, Validators.pattern(/\S/), Validators.maxLength(100)] }),
    apellidoPaterno: new FormControl('', { nonNullable: true, validators: [Validators.required, Validators.pattern(/\S/), Validators.maxLength(100)] }),
    apellidoMaterno: new FormControl('', { nonNullable: true, validators: [Validators.maxLength(100)] }),
    dni: new FormControl('', { nonNullable: true, validators: [Validators.required, Validators.pattern(/^\d{8}$/)] }),
    fechaNacimiento: new FormControl('', { nonNullable: true, validators: [Validators.required, control => {
      const value = control.value as string;
      return !value || value < this.today ? null : { past: true };
    }] }),
    genero: new FormControl<GenderChoice | ''>('', { nonNullable: true, validators: [Validators.required] }),
    correo: new FormControl('', { nonNullable: true, validators: [Validators.required, Validators.email, Validators.maxLength(254)] }),
    celular: new FormControl('', { nonNullable: true, validators: [Validators.required, Validators.pattern(/^\d{9}$/)] }),
    clave: new FormControl('', { nonNullable: true, validators: [
      Validators.required,
      Validators.minLength(8),
      Validators.maxLength(18),
      Validators.pattern(/^(?=.*[A-Za-z])(?=.*\d).{8,18}$/)
    ] })
  });
  loading = false;
  showPassword = false;
  returnUrl = '';
  reniecLoading = false;
  reniecStatus = '';
  private lastQueriedDni = '';

  constructor(private readonly auth: AuthService, private readonly router: Router,
      private readonly route: ActivatedRoute, private readonly errors: ErrorMessageService,
      @Optional() private readonly integracionesApi: IntegracionesApiService) { }

  ngOnInit(): void {
    const requestedUrl = this.route.snapshot.queryParamMap.get('returnUrl') ?? '';
    this.returnUrl = requestedUrl.startsWith('/') && !requestedUrl.startsWith('//') ? requestedUrl : '';
  }

  selectGender(choice: GenderChoice): void {
    this.form.controls.genero.setValue(choice);
    this.form.controls.genero.markAsTouched();
  }

  consultarDniReniec(manual = false): void {
    const dni = this.form.controls.dni.value.trim();
    if (!/^\d{8}$/.test(dni)) {
      if (manual) this.reniecStatus = 'Ingresa 8 dígitos para consultar RENIEC.';
      return;
    }
    if (!this.integracionesApi || this.reniecLoading) return;
    if (!manual && this.lastQueriedDni === dni) return;
    this.lastQueriedDni = dni;
    this.reniecLoading = true;
    this.reniecStatus = '';
    this.integracionesApi.consultarDni(dni).subscribe({
      next: res => {
        this.reniecLoading = false;
        if (res.nombres) {
          this.form.controls.nombre.setValue(this.toTitleCase(res.nombres));
          if (res.apellidoPaterno) {
            this.form.controls.apellidoPaterno.setValue(this.toTitleCase(res.apellidoPaterno));
          }
          if (res.apellidoMaterno) {
            this.form.controls.apellidoMaterno.setValue(this.toTitleCase(res.apellidoMaterno));
          }
          const resolvedGender = genderFromReniec(res.genero, res.nombres);
          this.form.controls.genero.setValue(resolvedGender);
          this.reniecStatus = res.fuente ? `Validado con RENIEC (${res.fuente}).` : 'Validado con RENIEC.';
        } else if (manual) {
          this.reniecStatus = res.mensaje || 'No se encontraron datos en RENIEC; puedes completar manualmente.';
        }
      },
      error: () => {
        this.reniecLoading = false;
        if (manual) this.reniecStatus = 'No se pudo consultar RENIEC en este momento.';
      }
    });
  }

  submit(): void {
    if (this.form.invalid || this.loading) { this.form.markAllAsTouched(); return; }
    this.errors.clear();
    this.loading = true;
    const raw = this.form.getRawValue();
    const { genero, ...rest } = raw;
    const payload = {
      ...rest,
      nombre: rest.nombre.trim(),
      apellidoPaterno: rest.apellidoPaterno.trim(),
      apellidoMaterno: rest.apellidoMaterno.trim(),
      correo: rest.correo.trim(),
      celular: rest.celular.trim()
    };
    this.auth.register(payload).subscribe({
      next: () => {
        if (genero) {
          saveUserAvatar(payload.dni, { mode: genero });
        }
        this.errors.clear();
        this.router.navigate(['/login'], {
          queryParams: { registrado: '1', ...(this.returnUrl ? { returnUrl: this.returnUrl } : {}) }
        });
      },
      error: () => this.loading = false
    });
  }

  normalizeDigits(controlName: 'dni' | 'celular', maxLen: number, event: Event): void {
    const input = event.target as HTMLInputElement | null;
    if (!input) return;
    const digits = input.value.replace(/\D+/g, '').slice(0, maxLen);
    if (input.value !== digits) {
      input.value = digits;
    }
    this.form.controls[controlName].setValue(digits, { emitEvent: false });
    if (controlName === 'dni') {
      if (digits.length === 8) {
        this.consultarDniReniec(false);
      } else {
        this.reniecStatus = '';
      }
    }
  }

  private toTitleCase(value: string): string {
    return value
      .trim()
      .toLowerCase()
      .replace(/(^|\s)\S/g, match => match.toUpperCase());
  }

  private localDate(date: Date): string {
    return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')}`;
  }

  private previousDay(): Date {
    const value = new Date();
    value.setDate(value.getDate() - 1);
    return value;
  }
}
