import { HttpClient, HttpHeaders } from '@angular/common/http';
import { Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';

export interface DniLookupResult {
  dni?: string;
  nombres: string;
  apellidoPaterno: string;
  apellidoMaterno: string;
  nombreCompleto?: string;
  fuente?: string;
  configurado?: boolean;
  mensaje?: string;
  genero?: string;
}

export interface FeriadoPeru {
  fecha: string;
  nombreLocal: string;
  nombre: string;
  fijo: boolean;
}

export interface RxNormMatch {
  rxcui: string;
  nombre: string;
  tty: string;
}

export interface MedicamentoItem {
  id?: number;
  codigo: string;
  rxcui?: string | null;
  nombre: string;
  presentacion: string;
  stock: number;
  precio: number;
  estado?: string;
  imagenUrl?: string | null;
}

export interface FamiliarItem {
  id: number;
  dni: string;
  nombres: string;
  apellidos: string;
  parentesco: string;
}

export interface RecetaResumen {
  id: number;
  citaId: number;
  doctor: string;
  diagnostico: string;
  fecha: string;
  items: Array<{ nombre: string; dosis: string; frecuencia: string; duracion: string }>;
}

export interface TransaccionPago {
  id: number;
  citaId: number;
  paciente: string;
  dni: string;
  proveedor: string;
  externalId: string;
  estado: string;
  monto: number;
  detalle: string;
  fecha: string;
}

export interface PaymentConfiguration {
  tarjetaDisponible: boolean;
  publicKey: string;
  monto: number;
}

export interface PaymentResult {
  estado: string;
  paymentId: string | null;
  citaId: number;
  monto: number;
  mensaje: string;
}

@Injectable({ providedIn: 'root' })
export class IntegracionesApiService {
  private readonly baseUrl = environment.apiBaseUrl;

  constructor(private readonly http: HttpClient) {}

  consultarDni(dni: string): Observable<DniLookupResult> {
    return this.http.get<DniLookupResult>(`${this.baseUrl}/integraciones/dni/${encodeURIComponent(dni)}`, { withCredentials: true });
  }

  feriados(anio: number): Observable<FeriadoPeru[]> {
    return this.http.get<FeriadoPeru[]>(`${this.baseUrl}/feriados/${anio}`, { withCredentials: true });
  }

  buscarRxNorm(q: string): Observable<RxNormMatch[]> {
    return this.http.get<RxNormMatch[]>(`${this.baseUrl}/medicamentos/rxnorm?q=${encodeURIComponent(q)}`, { withCredentials: true });
  }

  consultarAsistente(pregunta: string): Observable<{ respuesta: string; fuente: string; geminiActivo: boolean }> {
    return this.http.post<{ respuesta: string; fuente: string; geminiActivo: boolean }>(
      `${this.baseUrl}/asistente/consultar`,
      { pregunta },
      { withCredentials: true }
    );
  }

  consultarAsistentePublico(pregunta: string): Observable<{ respuesta: string; fuente: string; geminiActivo: boolean }> {
    return this.http.get<{ respuesta: string; fuente: string; geminiActivo: boolean }>(
      `${this.baseUrl}/publico/asistente`,
      { params: { pregunta }, withCredentials: true }
    );
  }

  descargarTicketPdf(citaId: number): Observable<Blob> {
    return this.http.get(`${this.baseUrl}/citas/${citaId}/ticket.pdf`, { responseType: 'blob', withCredentials: true });
  }

  descargarRecetaPdf(recetaId: number): Observable<Blob> {
    return this.http.get(`${this.baseUrl}/recetas/${recetaId}/pdf`, { responseType: 'blob', withCredentials: true });
  }

  configuracionPago(citaId: number): Observable<PaymentConfiguration> {
    return this.http.get<PaymentConfiguration>(
      `${this.baseUrl}/pagos/mercadopago/configuracion?citaId=${encodeURIComponent(citaId)}`,
      { withCredentials: true }
    );
  }

  pagarConTarjeta(payload: { citaId: number; token: string; paymentMethodId: string; cuotas: number }, idempotencyKey: string): Observable<PaymentResult> {
    return this.http.post<PaymentResult>(`${this.baseUrl}/pagos/mercadopago/tarjeta`, payload, {
      headers: new HttpHeaders({ 'X-Idempotency-Key': idempotencyKey }), withCredentials: true
    });
  }

  registrarPagoWallet(metodo: 'YAPE' | 'PLIN', payload: { citaId: number; celular?: string; codigoOperacion?: string }, idempotencyKey: string): Observable<PaymentResult> {
    return this.http.post<PaymentResult>(`${this.baseUrl}/pagos/wallet/${metodo}`, payload, {
      headers: new HttpHeaders({ 'X-Idempotency-Key': idempotencyKey }), withCredentials: true
    });
  }

  registrarPagoInterno(metodo: 'TARJETA' | 'YAPE' | 'PLIN', payload: { citaId: number; celular?: string; codigoOperacion?: string }, idempotencyKey: string): Observable<PaymentResult> {
    return this.http.post<PaymentResult>(`${this.baseUrl}/pagos/interno/${metodo}`, payload, {
      headers: new HttpHeaders({ 'X-Idempotency-Key': idempotencyKey }), withCredentials: true
    });
  }

  verificarPagoMp(paymentId: string): Observable<{ estado: string; paymentId: string; citaId: number | null; detalle: string }> {
    return this.http.get<{ estado: string; paymentId: string; citaId: number | null; detalle: string }>(
      `${this.baseUrl}/pagos/mercadopago/verificar?paymentId=${encodeURIComponent(paymentId)}`,
      { withCredentials: true }
    );
  }

  // Paciente
  listarFamiliares(): Observable<FamiliarItem[]> {
    return this.http.get<FamiliarItem[]>(`${this.baseUrl}/pacientes/familiares`, { withCredentials: true });
  }

  agregarFamiliar(payload: { dni: string; nombres: string; apellidos: string; parentesco: string }): Observable<{ id: number }> {
    return this.http.post<{ id: number }>(`${this.baseUrl}/pacientes/familiares`, payload, { withCredentials: true });
  }

  eliminarFamiliar(id: number): Observable<{ ok: boolean }> {
    return this.http.delete<{ ok: boolean }>(`${this.baseUrl}/pacientes/familiares/${id}`, { withCredentials: true });
  }

  misRecetas(): Observable<RecetaResumen[]> {
    return this.http.get<RecetaResumen[]>(`${this.baseUrl}/pacientes/recetas`, { withCredentials: true });
  }

  // Doctor
  verFichaConsulta(citaId: number): Observable<{
    citaId: number; paciente: string; dni: string; motivoConsulta: string; notasClinicas: string; diagnostico: string; finalizada: boolean;
  }> {
    return this.http.get<{
      citaId: number; paciente: string; dni: string; motivoConsulta: string; notasClinicas: string; diagnostico: string; finalizada: boolean;
    }>(`${this.baseUrl}/doctor/consultas/${citaId}`, { withCredentials: true });
  }

  guardarFichaConsulta(citaId: number, payload: { motivoConsulta: string; notasClinicas: string; diagnostico: string; finalizar: boolean }): Observable<{ citaId: number; finalizada: boolean }> {
    return this.http.put<{ citaId: number; finalizada: boolean }>(`${this.baseUrl}/doctor/consultas/${citaId}`, payload, { withCredentials: true });
  }

  stockMedicamentosDoctor(): Observable<MedicamentoItem[]> {
    return this.http.get<MedicamentoItem[]>(`${this.baseUrl}/doctor/medicamentos-stock`, { withCredentials: true });
  }

  emitirReceta(payload: {
    citaId: number; diagnostico: string; indicacionesGenerales: string; estado: string;
    items: Array<{ medicamentoId?: number | null; nombreMedicamento: string; rxcui?: string; dosis: string; frecuencia: string; duracion: string; indicaciones: string }>;
  }): Observable<{ id: number; estado: string }> {
    return this.http.post<{ id: number; estado: string }>(`${this.baseUrl}/doctor/recetas`, payload, { withCredentials: true });
  }

  // Recepción
  listarTransacciones(): Observable<TransaccionPago[]> {
    return this.http.get<TransaccionPago[]>(`${this.baseUrl}/recepcionista/transacciones`, { withCredentials: true });
  }

  confirmarPagoWallet(transaccionId: number): Observable<TransaccionPago> {
    return this.http.patch<TransaccionPago>(`${this.baseUrl}/recepcionista/transacciones/${transaccionId}/confirmar`, {}, { withCredentials: true });
  }

  // Administrador
  listarTransaccionesAdmin(): Observable<TransaccionPago[]> {
    return this.http.get<TransaccionPago[]>(`${this.baseUrl}/administrador/transacciones`, { withCredentials: true });
  }

  detalleTransaccionAdmin(id: number): Observable<TransaccionPago> {
    return this.http.get<TransaccionPago>(`${this.baseUrl}/administrador/transacciones/${id}`, { withCredentials: true });
  }

  listarMedicamentosAdmin(): Observable<MedicamentoItem[]> {
    return this.http.get<MedicamentoItem[]>(`${this.baseUrl}/administrador/medicamentos`, { withCredentials: true });
  }

  crearMedicamentoAdmin(payload: MedicamentoItem): Observable<MedicamentoItem> {
    return this.http.post<MedicamentoItem>(`${this.baseUrl}/administrador/medicamentos`, payload, { withCredentials: true });
  }

  actualizarMedicamentoAdmin(id: number, payload: Partial<MedicamentoItem>): Observable<MedicamentoItem> {
    return this.http.put<MedicamentoItem>(`${this.baseUrl}/administrador/medicamentos/${id}`, payload, { withCredentials: true });
  }

  recetasRecientesAdmin(): Observable<Array<{ id: number; paciente: string; doctor: string; estado: string; fecha: string }>> {
    return this.http.get<Array<{ id: number; paciente: string; doctor: string; estado: string; fecha: string }>>(
      `${this.baseUrl}/administrador/recetas-recientes`,
      { withCredentials: true }
    );
  }

  resumenReportesAdmin(desde?: string, hasta?: string): Observable<{ total: number; atendidas: number; ausencias: number; servicios: number }> {
    const params = new URLSearchParams();
    if (desde) params.set('desde', desde);
    if (hasta) params.set('hasta', hasta);
    const qs = params.toString();
    return this.http.get<{ total: number; atendidas: number; ausencias: number; servicios: number }>(
      `${this.baseUrl}/administrador/reportes/resumen${qs ? '?' + qs : ''}`,
      { withCredentials: true }
    );
  }

  descargarReporteExcel(desde?: string, hasta?: string): Observable<Blob> {
    const params = new URLSearchParams();
    if (desde) params.set('desde', desde);
    if (hasta) params.set('hasta', hasta);
    const qs = params.toString();
    return this.http.get(`${this.baseUrl}/administrador/reportes/citas.xlsx${qs ? '?' + qs : ''}`, {
      responseType: 'blob',
      withCredentials: true
    });
  }

  estadoIntegracionesAdmin(): Observable<Array<{ nombre: string; categoria: string; activo: boolean; detalle: string }>> {
    return this.http.get<Array<{ nombre: string; categoria: string; activo: boolean; detalle: string }>>(
      `${this.baseUrl}/administrador/integraciones/estado`,
      { withCredentials: true }
    );
  }
}
