import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { environment } from '../../../environments/environment';
import { IntegracionesApiService } from './integraciones-api.service';

describe('IntegracionesApiService (Sprint 4)', () => {
  let service: IntegracionesApiService;
  let httpMock: HttpTestingController;
  const baseUrl = environment.apiBaseUrl;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()]
    });
    service = TestBed.inject(IntegracionesApiService);
    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    httpMock.verify();
  });

  it('gestiona recetas (misRecetas, emitirReceta, descargarRecetaPdf, recetasRecientesAdmin)', () => {
    service.misRecetas().subscribe(res => expect(res.length).toBe(1));
    const reqMis = httpMock.expectOne(`${baseUrl}/pacientes/recetas`);
    expect(reqMis.request.method).toBe('GET');
    expect(reqMis.request.withCredentials).toBeTrue();
    reqMis.flush([{ id: 1, citaId: 10, doctor: 'Dra. Carmen', diagnostico: 'Control', fecha: '2026-12-10', items: [] }]);

    const payload = {
      citaId: 10,
      diagnostico: 'Faringitis',
      indicacionesGenerales: 'Tomar agua',
      estado: 'EMITIDA',
      items: [{ medicamentoId: 1, nombreMedicamento: 'Amoxicilina', rxcui: '723', dosis: '1 cap', frecuencia: 'c/8h', duracion: '7 días', indicaciones: '' }]
    };
    service.emitirReceta(payload).subscribe(res => expect(res.estado).toBe('EMITIDA'));
    const reqEmit = httpMock.expectOne(`${baseUrl}/doctor/recetas`);
    expect(reqEmit.request.method).toBe('POST');
    expect(reqEmit.request.withCredentials).toBeTrue();
    expect(reqEmit.request.body).toEqual(payload);
    reqEmit.flush({ id: 55, estado: 'EMITIDA' });

    service.descargarRecetaPdf(55).subscribe(blob => expect(blob.size).toBeGreaterThan(0));
    const reqPdf = httpMock.expectOne(`${baseUrl}/recetas/55/pdf`);
    expect(reqPdf.request.method).toBe('GET');
    expect(reqPdf.request.responseType).toBe('blob');
    reqPdf.flush(new Blob(['%PDF-1.4'], { type: 'application/pdf' }));

    service.recetasRecientesAdmin().subscribe(res => expect(res[0].id).toBe(55));
    const reqRecientes = httpMock.expectOne(`${baseUrl}/administrador/recetas-recientes`);
    expect(reqRecientes.request.method).toBe('GET');
    reqRecientes.flush([{ id: 55, paciente: 'Ana Torres', doctor: 'Dra. Carmen', estado: 'EMITIDA', fecha: '2026-12-10' }]);
  });

  it('gestiona farmacia y catálogo RxNorm', () => {
    service.listarMedicamentosAdmin().subscribe(res => expect(res.length).toBe(1));
    const reqList = httpMock.expectOne(`${baseUrl}/administrador/medicamentos`);
    expect(reqList.request.method).toBe('GET');
    reqList.flush([{ id: 1, codigo: 'MED-001', nombre: 'Amoxicilina 500 mg', presentacion: 'Cápsula', stock: 84, precio: 1.2, estado: 'DISPONIBLE' }]);

    const newMed = { codigo: 'MED-010', rxcui: '161', nombre: 'Paracetamol 500 mg', presentacion: 'Tableta', stock: 30, precio: 0.5 };
    service.crearMedicamentoAdmin(newMed).subscribe(res => expect(res.codigo).toBe('MED-010'));
    const reqCreate = httpMock.expectOne(`${baseUrl}/administrador/medicamentos`);
    expect(reqCreate.request.method).toBe('POST');
    expect(reqCreate.request.body).toEqual(newMed);
    reqCreate.flush({ ...newMed, id: 10, estado: 'DISPONIBLE' });

    service.actualizarMedicamentoAdmin(10, { stock: 5 }).subscribe(res => expect(res.estado).toBe('STOCK_BAJO'));
    const reqUpdate = httpMock.expectOne(`${baseUrl}/administrador/medicamentos/10`);
    expect(reqUpdate.request.method).toBe('PUT');
    reqUpdate.flush({ ...newMed, id: 10, stock: 5, estado: 'STOCK_BAJO' });

    service.stockMedicamentosDoctor().subscribe(res => expect(res.length).toBe(1));
    const reqStock = httpMock.expectOne(`${baseUrl}/doctor/medicamentos-stock`);
    expect(reqStock.request.method).toBe('GET');
    reqStock.flush([{ id: 1, codigo: 'MED-001', nombre: 'Amoxicilina 500 mg', presentacion: 'Cápsula', stock: 84, precio: 1.2, estado: 'DISPONIBLE' }]);

    service.buscarRxNorm('Paracetamol').subscribe(res => expect(res[0].rxcui).toBe('198440'));
    const reqRx = httpMock.expectOne(`${baseUrl}/medicamentos/rxnorm?q=Paracetamol`);
    expect(reqRx.request.method).toBe('GET');
    reqRx.flush([{ rxcui: '198440', nombre: 'Acetaminophen 500 MG Oral Tablet', tty: 'SCD' }]);
  });

  it('gestiona familiares del paciente (listar, agregar, eliminar)', () => {
    service.listarFamiliares().subscribe(res => expect(res.length).toBe(1));
    const reqList = httpMock.expectOne(`${baseUrl}/pacientes/familiares`);
    expect(reqList.request.method).toBe('GET');
    reqList.flush([{ id: 7, dni: '71234567', nombres: 'Mateo', apellidos: 'Quispe', parentesco: 'Hijo' }]);

    const famPayload = { dni: '71234567', nombres: 'Mateo', apellidos: 'Quispe', parentesco: 'Hijo' };
    service.agregarFamiliar(famPayload).subscribe(res => expect(res.id).toBe(7));
    const reqAdd = httpMock.expectOne(`${baseUrl}/pacientes/familiares`);
    expect(reqAdd.request.method).toBe('POST');
    expect(reqAdd.request.body).toEqual(famPayload);
    reqAdd.flush({ id: 7 });

    service.eliminarFamiliar(7).subscribe(res => expect(res.ok).toBeTrue());
    const reqDel = httpMock.expectOne(`${baseUrl}/pacientes/familiares/7`);
    expect(reqDel.request.method).toBe('DELETE');
    expect(reqDel.request.withCredentials).toBeTrue();
    reqDel.flush({ ok: true });
  });

  it('consulta reportes Excel/resumen e integraciones', () => {
    service.resumenReportesAdmin('2026-12-01', '2026-12-31').subscribe(res => expect(res.total).toBe(5));
    const reqRes = httpMock.expectOne(`${baseUrl}/administrador/reportes/resumen?desde=2026-12-01&hasta=2026-12-31`);
    expect(reqRes.request.method).toBe('GET');
    reqRes.flush({ total: 5, atendidas: 3, ausencias: 1, servicios: 1 });

    service.descargarReporteExcel('2026-12-01', '2026-12-31').subscribe(blob => expect(blob).toBeTruthy());
    const reqXlsx = httpMock.expectOne(`${baseUrl}/administrador/reportes/citas.xlsx?desde=2026-12-01&hasta=2026-12-31`);
    expect(reqXlsx.request.responseType).toBe('blob');
    reqXlsx.flush(new Blob(['PK']));

    service.estadoIntegracionesAdmin().subscribe(res => expect(res.length).toBe(1));
    httpMock.expectOne(`${baseUrl}/administrador/integraciones/estado`).flush([{ nombre: 'RENIEC', categoria: 'Identidad', activo: true, detalle: 'OK' }]);

    service.listarTransaccionesAdmin().subscribe(res => expect(res.length).toBe(1));
    const reqTxAdmin = httpMock.expectOne(`${baseUrl}/administrador/transacciones`);
    expect(reqTxAdmin.request.method).toBe('GET');
    expect(reqTxAdmin.request.withCredentials).toBeTrue();
    reqTxAdmin.flush([{ id: 1, citaId: 10, paciente: 'Ana Torres', dni: '70000001', proveedor: 'MERCADOPAGO_TARJETA', externalId: 'MP-1', estado: 'APROBADO', monto: 40, detalle: 'OK', fecha: '2026-12-10' }]);

    service.detalleTransaccionAdmin(1).subscribe(res => expect(res.id).toBe(1));
    const reqTxDet = httpMock.expectOne(`${baseUrl}/administrador/transacciones/1`);
    expect(reqTxDet.request.method).toBe('GET');
    reqTxDet.flush({ id: 1, citaId: 10, paciente: 'Ana Torres', dni: '70000001', proveedor: 'MERCADOPAGO_TARJETA', externalId: 'MP-1', estado: 'APROBADO', monto: 40, detalle: 'OK', fecha: '2026-12-10' });

    service.listarTransacciones().subscribe(res => expect(res.length).toBe(1));
    const reqTxRec = httpMock.expectOne(`${baseUrl}/recepcionista/transacciones`);
    expect(reqTxRec.request.method).toBe('GET');
    reqTxRec.flush([{ id: 1, citaId: 10, paciente: 'Ana Torres', dni: '70000001', proveedor: 'MERCADOPAGO_TARJETA', externalId: 'MP-1', estado: 'APROBADO', monto: 40, detalle: 'OK', fecha: '2026-12-10' }]);

    service.consultarDni('72050729').subscribe(res => expect(res.nombres).toBe('Fabrizio'));
    httpMock.expectOne(`${baseUrl}/integraciones/dni/72050729`).flush({
      nombres: 'Fabrizio', apellidoPaterno: 'Durand', apellidoMaterno: 'Bendezu'
    });

    service.feriados(2026).subscribe(res => expect(res.length).toBe(1));
    httpMock.expectOne(`${baseUrl}/feriados/2026`).flush([{ fecha: '2026-07-28', nombreLocal: 'Fiestas Patrias', nombre: 'Independence Day', fijo: true }]);

    service.consultarAsistente('horario').subscribe(r => expect(r.geminiActivo).toBeTrue());
    httpMock.expectOne(`${baseUrl}/asistente/consultar`).flush({ respuesta: 'Lun-Sáb', fuente: 'Gemini', geminiActivo: true });

    service.descargarTicketPdf(42).subscribe(b => expect(b.size).toBeGreaterThan(0));
    httpMock.expectOne(`${baseUrl}/citas/42/ticket.pdf`).flush(new Blob(['%PDF']));

    service.configuracionPago(42).subscribe(r => expect(r.monto).toBe(40));
    const configReq = httpMock.expectOne(`${baseUrl}/pagos/mercadopago/configuracion?citaId=42`);
    expect(configReq.request.method).toBe('GET');
    configReq.flush({ tarjetaDisponible: true, publicKey: 'public-key', monto: 40 });

    const cardPayload = { citaId: 42, token: 'card-token', paymentMethodId: 'visa', cuotas: 1 };
    service.pagarConTarjeta(cardPayload, '00000000-0000-4000-8000-000000000042').subscribe(r => expect(r.estado).toBe('PENDIENTE_WEBHOOK'));
    const cardReq = httpMock.expectOne(`${baseUrl}/pagos/mercadopago/tarjeta`);
    expect(cardReq.request.method).toBe('POST');
    expect(cardReq.request.headers.get('X-Idempotency-Key')).toBe('00000000-0000-4000-8000-000000000042');
    expect(cardReq.request.body).toEqual(cardPayload);
    expect(cardReq.request.body.cardNumber).toBeUndefined();
    expect(cardReq.request.body.expirationDate).toBeUndefined();
    expect(cardReq.request.body.securityCode).toBeUndefined();
    cardReq.flush({ estado: 'PENDIENTE_WEBHOOK', paymentId: 'PAY-42', citaId: 42, monto: 40, mensaje: 'pending' });

    service.registrarPagoWallet('YAPE', { citaId: 42, celular: '987654321', codigoOperacion: '123456' }, '00000000-0000-4000-8000-000000000043')
      .subscribe(r => expect(r.estado).toBe('PENDIENTE_VERIFICACION'));
    const walletReq = httpMock.expectOne(`${baseUrl}/pagos/wallet/YAPE`);
    expect(walletReq.request.method).toBe('POST');
    expect(walletReq.request.headers.get('X-Idempotency-Key')).toBe('00000000-0000-4000-8000-000000000043');
    walletReq.flush({ estado: 'PENDIENTE_VERIFICACION', paymentId: null, citaId: 42, monto: 40, mensaje: 'Pago registrado.' });

    service.verificarPagoMp('PAY-9').subscribe(r => expect(r.estado).toBe('APROBADO'));
    httpMock.expectOne(`${baseUrl}/pagos/mercadopago/verificar?paymentId=PAY-9`).flush({
      estado: 'APROBADO', paymentId: 'PAY-9', citaId: 42, detalle: 'approved'
    });

    service.confirmarPagoWallet(7).subscribe(r => expect(r.estado).toBe('APROBADO'));
    const cajaReq = httpMock.expectOne(`${baseUrl}/recepcionista/transacciones/7/confirmar`);
    expect(cajaReq.request.method).toBe('PATCH');
    cajaReq.flush({ id: 7, estado: 'APROBADO' });

    service.verFichaConsulta(42).subscribe(f => expect(f.dni).toBe('70000001'));
    httpMock.expectOne(`${baseUrl}/doctor/consultas/42`).flush({
      citaId: 42, paciente: 'Ana', dni: '70000001', motivoConsulta: 'Dolor', notasClinicas: 'Ok', diagnostico: 'Control', finalizada: false
    });

    service.guardarFichaConsulta(42, { motivoConsulta: 'Dolor', notasClinicas: 'Ok', diagnostico: 'Control', finalizar: true })
      .subscribe(f => expect(f.finalizada).toBeTrue());
    const fichaPut = httpMock.expectOne(`${baseUrl}/doctor/consultas/42`);
    expect(fichaPut.request.method).toBe('PUT');
    fichaPut.flush({ citaId: 42, finalizada: true });

    service.resumenReportesAdmin().subscribe(r => expect(r.total).toBe(2));
    httpMock.expectOne(`${baseUrl}/administrador/reportes/resumen`).flush({ total: 2, atendidas: 1, ausencias: 0, servicios: 1 });

    service.descargarReporteExcel().subscribe(b => expect(b).toBeTruthy());
    httpMock.expectOne(`${baseUrl}/administrador/reportes/citas.xlsx`).flush(new Blob(['PK']));
  });
});
