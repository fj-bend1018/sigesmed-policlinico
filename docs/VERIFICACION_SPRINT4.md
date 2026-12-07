# Verificación de QA y Cobertura — Sprint 4 (Cierre en `fix/sprint4-cierre`)

- **Fecha de cierre:** 2026-12-04
- **Rama de cierre:** `fix/sprint4-cierre` (creada desde `test/sprint4-verificacion`)
- **Ramas/tags protegidos (sin modificar):** `master` (`c3f9571`), `avance3-entrega-final` (`8a7991a`)
- **Alcance:** Cierre TDD de los 3 hallazgos abiertos (`BUG-06`, `BUG-07`, `BUG-08`), validación IDOR, pruebas automatizadas de backend (`JUnit 5` + `MockMvc` + `Mockito` + `MockRestServiceServer` + `Flyway`), pruebas de frontend (`Karma` + `Jasmine`), revisión de pantallas Sprint 4, prueba manual E2E en local y reporte `JaCoCo`.

---

## 1. Resumen Antes vs. Después (Pruebas y Cobertura)

> **Nota sobre línea base:** Antes de añadir pruebas al Sprint 4, la referencia documentada del Avance 3 (previa a los módulos nuevos) era **164 pruebas backend** (162 unitarias/MockMvc + 2 `@Tag("integration")`), **4 pruebas frontend** y **88,4 % líneas / 68,6 % ramas**. Al medir el código ya fusionado del Sprint 4 sobre las clases nuevas sin pruebas, la línea base real medida con JaCoCo antes de los cambios de QA era **54,41 % líneas / 38,91 % ramas**.

### 1.1 Pruebas automatizadas

| Suite | Antes (Sprint 4 sin pruebas) | En `test/sprint4-verificacion` | Cierre (`fix/sprint4-cierre`) | Estado |
|---|---:|---:|---:|---|
| Backend (`mvn test` / `mvn verify`, grupo por defecto) | 162 | 231 | **238** | 238 aprobadas, 0 fallos, 0 errores, 0 omitidas |
| Backend `@Tag("integration")` (`-Pintegration`) | 2 | 2 | **2** | Excluidas por defecto en `pom.xml` (total repo: 240) |
| Frontend (`ng test --watch=false --browsers=ChromeHeadless`) | 4 | 10 | **11** | 11 aprobadas, 0 fallos |

### 1.2 Cobertura JaCoCo (Global y paquetes/controladores nuevos)

| Ámbito | Líneas (Antes → Cierre) | Instrucciones (Antes → Cierre) | Ramas (Antes → Cierre) |
|---|---|---|---|
| **Global proyecto (`sigesmed-api`)** | `54,41 %` (1160/2132) → **`90,51 %` (1964/2170)** | `46,96 %` (6712/14293) → **`90,76 %` (13113/14448)** | `38,91 %` (351/902) → **`68,10 %` (632/928)** |
| **Paquete `com.sigesmed.api.service.integracion`** | `0,00 %` (0/491) → **`93,74 %` (464/495)** | `0,00 %` (0/4837) → **`96,12 %` (4663/4851)** | `0,00 %` (0/274) → **`67,15 %` (184/274)** |
| **Controladores nuevos Sprint 4 (6 clases)** | `0,00 %` (0/193) → **`99,09 %` (218/220)** | `0,00 %` (0/1245) → **`94,42 %` (1269/1344)** | `0,00 %` (0/102) → **`70,00 %` (84/120)** |

### 1.3 Desglose JaCoCo por clase nueva (medido tras cierre)

| Paquete | Clase | Líneas cubiertas | Ramas cubiertas |
|---|---|---|---|
| `controller` | `DoctorClinicoController` | 53 / 55 | 28 / 38 |
| `controller` | `FarmaciaAdminController` | 48 / 48 | 25 / 40 |
| `controller` | `PacienteModulosController` | 30 / 30 | 6 / 8 |
| `controller` | `RecepcionPagosController` | 17 / 17 | 2 / 4 |
| `controller` | `AdminPagosController` | 6 / 6 | — |
| `controller` | `IntegracionesController` | 64 / 64 | 23 / 30 |
| `service.integracion` | `AsistenteService` (+ record) | 53 / 54 | 31 / 42 |
| `service.integracion` | `DocumentoExportService` | 116 / 123 | 24 / 32 |
| `service.integracion` | `FeriadosService` (+ record) | 39 / 40 | 5 / 8 |
| `service.integracion` | `MercadoPagoService` (+ records) | 103 / 110 | 54 / 78 |
| `service.integracion` | `ReniecService` (+ `DniLookupResult`) | 59 / 69 | 33 / 64 |
| `service.integracion` | `RxNormService` (+ record) | 94 / 99 | 37 / 50 |

### 1.4 Salida real de ejecución final

```text
# Backend: mvn verify -f backend/pom.xml (tras limpiar .class y jacoco.exec por bloqueo de IDE en service/integracion)
[INFO] Tests run: 238, Failures: 0, Errors: 0, Skipped: 0
[INFO] --- jacoco:0.8.16:report (coverage-report) @ sigesmed-api ---
[INFO] Analyzed bundle 'sigesmed-api' with 103 classes
[INFO] BUILD SUCCESS

# Frontend: npm --prefix frontend test -- --watch=false --browsers=ChromeHeadless
Chrome Headless 158.0.0.0 (Windows 10): Executed 11 of 11 SUCCESS (1.185 secs / 1.131 secs)
TOTAL: 11 SUCCESS
```

---

## 2. Validación TDD del Fallo IDOR y Cierre de Bugs (Paso 1–3)

1. **IDOR médico (Paso 1 — TDD):** En rojo, `verFicha` y `guardarFicha` devolvieron `200` y `emitirReceta` llegó a persistencia (`500` NPE en mock) para un médico distinto. Tras validar pertenencia (`DoctorClinicoController`, `IntegracionesController.recetaPdf`, `GlobalExceptionHandler`), devolvieron **`403 Forbidden`** tanto en unitarias como en la prueba E2E real (`GET=403, PUT=403, POST_RECETA=403` contra cita ajena).
2. **BUG-07 (Webhook Mercado Pago fail-closed — TDD):** Prueba roja `validarFirmaWebhook_sinSecretoYSinFlagDevuelveFalse` falló con `<false> but was: <true>`. Al añadir `sigesmed.mp.permitir-webhook-sin-firma=false` por defecto (documentada solo para desarrollo local), devolvió `false` (`401 Unauthorized` en endpoint real sin cabecera de firma).
3. **BUG-08 (Pagos en portal Admin — TDD):** Añadido `AdminPagosController` (`/api/v1/administrador/transacciones` y `/{id}`) reutilizando `RecepcionPagosController.toMap`, dejando `/recepcionista/**` cerrado a otros roles (`403`), y conectando `role-portal.component.ts` + `integraciones-api.service.ts` + `/administrador/pagos`. Verificado en `AdminPagosControllerTest` (`5/5`), `RecepcionPagosControllerTest` (`6/6`), `ng test` (`11/11`) y E2E real.
4. **BUG-06 (Reportes sin `findAll()` — TDD):** Prueba roja con `verify(citaRepo, never()).findAll()` falló confirmando carga completa en memoria. Se reemplazó por `CitaRepository.findForReportBetween(desde, hasta)` con `JOIN FETCH`, validado en `FarmaciaAdminControllerTest` (`9/9`) y en ejecución real sobre PostgreSQL 17.11.

---

## 3. Casos de Prueba de Caja Negra (Sprint 4)

| ID | HU / Módulo | Precondición | Pasos | Resultado esperado | Resultado obtenido | Estado |
|---|---|---|---|---|---|---|
| **CN-CON-001** | Consulta clínica (`DoctorClinicoController`) | Doctor A autenticado con cita propia | `GET /api/v1/doctor/consultas/{citaId}` | `200 OK` con datos de paciente y ficha | `200 OK` en MockMvc y E2E real (`citaId=51`) | **Aprobado** |
| **CN-CON-002** | Consulta clínica | Doctor A autenticado con cita propia | `PUT /api/v1/doctor/consultas/{citaId}` con `finalizar:false` | `200 OK`, mantiene estado de cita | `200 OK`, `finalizada=false`, `citaRepo.save` no invocado | **Aprobado** |
| **CN-CON-003** | Consulta clínica | Doctor A autenticado con cita propia | `PUT /api/v1/doctor/consultas/{citaId}` con `finalizar:true` | `200 OK`, cita pasa a `ATENDIDA` | `200 OK`, `finalizada=True`, `citaEstado=ATENDIDA` en E2E real | **Aprobado** |
| **CN-CON-004** | Consulta clínica (IDOR) | Doctor distinto intenta abrir/editar cita ajena | `GET` y `PUT /api/v1/doctor/consultas/{otraCitaId}` | `403 Forbidden` | `403 Forbidden` verificado en MockMvc y E2E real (`citaId=50`) | **Aprobado** |
| **CN-CON-005** | Consulta clínica (Seguridad / 404) | Cita inexistente #999, sin sesión o rol distinto | `GET /doctor/consultas/999` y `/20` | `404` si no existe, `401` anónimo, `403` otro rol | `404`, `401` y `403` verificados | **Aprobado** |
| **CN-REC-001** | Recetas (`DoctorClinicoController`) | Doctor A autenticado con cita propia y medicamento en stock | `POST /api/v1/doctor/recetas` con ítems válidos | `200 OK`, estado `EMITIDA` | `200 OK`, `id=1`, `estado=EMITIDA` en E2E real (2 ítems) | **Aprobado** |
| **CN-REC-002** | Recetas (medicamento opcional) | Doctor A autenticado con cita propia | `POST /api/v1/doctor/recetas` con `medicamentoId: null` | `200 OK`, registra ítem sin FK a inventario | `200 OK` verificado en MockMvc y en ítem #2 de la prueba E2E | **Aprobado** |
| **CN-REC-003** | Recetas (validación ítems) | Doctor A autenticado | `POST /api/v1/doctor/recetas` con `items: []` | `400 Bad Request` | `400 Bad Request`, `recetaRepo.save` nunca invocado | **Aprobado** |
| **CN-REC-004** | Recetas (IDOR médico) | Doctor distinto emite receta sobre cita ajena | `POST /api/v1/doctor/recetas` con `citaId` ajeno | `403 Forbidden` | `403 Forbidden` en MockMvc y E2E real (`POST_RECETA=403`) | **Aprobado** |
| **CN-REC-005** | Recetas paciente (`PacienteModulosController`) | Paciente titular autenticado | `GET /api/v1/pacientes/recetas` | `200 OK`, solo recetas del titular | `200 OK` (1 receta en E2E real, consulta filtrada por `paciente.id`) | **Aprobado** |
| **CN-REC-006** | PDF Receta y Ticket (`IntegracionesController`) | Cita y receta existentes | `GET /recetas/{id}/pdf` y `/citas/{id}/ticket.pdf` | `200 application/pdf` (`%PDF-`) titular; `403` ajeno; `401` anónimo | E2E: `2447B` (`%PDF-`) y `2639B` (`%PDF-`); `403`/`401` en MockMvc | **Aprobado** |
| **CN-FAR-001** | Farmacia (`FarmaciaAdminController`) | Rol `ADMINISTRADOR` autenticado | `POST /administrador/medicamentos` stock 50, 10 y 0 | `DISPONIBLE`, `STOCK_BAJO` y `AGOTADO` | Verificado en MockMvc y en E2E real | **Aprobado** |
| **CN-FAR-002** | Farmacia (código duplicado) | Ya existe medicamento `MED-001` | `POST /administrador/medicamentos` con código repetido | `409 Conflict` | `409 Conflict` | **Aprobado** |
| **CN-FAR-003** | Farmacia (edición) | Medicamento existente | `PUT /administrador/medicamentos/{id}` cambiando stock | `200 OK` y recalcula estado (`404` inexistente) | E2E: `0→AGOTADO`, `10→STOCK_BAJO`, `25→DISPONIBLE`; `404` en MockMvc | **Aprobado** |
| **CN-FAR-004** | Farmacia (`/recetas-recientes`) | Rol `ADMINISTRADOR` autenticado | `GET /administrador/recetas-recientes` | `200 OK` con últimas recetas | `200 OK` (`FarmaciaAdminControllerTest`) | **Aprobado** |
| **CN-FAR-005** | Farmacia (Autorización) | Usuario `PACIENTE`, `DOCTOR` o anónimo | `GET /administrador/medicamentos` | `403` no admin, `401` anónimo | `403` y `401` verificados | **Aprobado** |
| **CN-FAM-001** | Familiares (`PacienteModulosController`) | Paciente titular autenticado | `POST /pacientes/familiares` DNI `"73334444"` | `200 OK` y devuelve ID | E2E: `200 OK` (`id=2`), presente en listado | **Aprobado** |
| **CN-FAM-002** | Familiares (DNI inválido) | Paciente titular autenticado | `POST /pacientes/familiares` con `"1234567"` / `"1234567A"` | `400 Bad Request` | `400 Bad Request` | **Aprobado** |
| **CN-FAM-003** | Familiares (Listado) | Paciente titular autenticado | `GET /pacientes/familiares` | `200 OK` solo del titular | `200 OK` en MockMvc y E2E real | **Aprobado** |
| **CN-FAM-004** | Familiares (Eliminar propio / ajeno) | Familiar propio y de otro titular | `DELETE /pacientes/familiares/{id}` | `200 OK` propio; `403` ajeno; `404` inexistente | E2E: `200 (ok=True)` propio; MockMvc: `403` ajeno y `404` | **Aprobado** |
| **CN-PAG-001** | Pagos (`RecepcionPagosController`) | Rol `RECEPCIONISTA` autenticado | `GET /recepcionista/transacciones` y `/{id}` | `200 OK` y `404` inexistente | `200 OK` y `404` verificados | **Aprobado** |
| **CN-PAG-002** | Mercado Pago preferencia (con token) | Titular autenticado y token configurado | `POST /pagos/mercadopago/preferencia` | `configurado=true`, `preferenceId` generado, tx `PENDIENTE` | Mock (`PREF-123`) y E2E real (`200`, `configurado=True`, prefId 47 chars) | **Aprobado** |
| **CN-PAG-003** | Mercado Pago sin credencial | `accessToken` vacío | `crearPreferenciaParaUsuario` | 0 llamadas HTTP, `configurado=false`, tx `PENDIENTE` | `server.verify()` sin HTTP, tx `PENDIENTE` | **Aprobado** |
| **CN-PAG-004** | Webhook MP (firma HMAC válida/inválida) | `webhookSecret` configurado | `POST /pagos/mercadopago/webhook` válida y alterada | `200` válida + cita `CONFIRMADA`; `401` alterada | Verificado en `MercadoPagoServiceTest` e `IntegracionesControllerTest` | **Aprobado** |
| **CN-PAG-005** | Webhook MP repetido (idempotencia) | Ya existe `PagoTransaccion` con `external_id` | Segundo llamado `verificarYRegistrarPago` | No duplica transacción ni repite HTTP | `txRepo.save` invocado 1 sola vez | **Aprobado** |
| **CN-PAG-006** | Webhook MP sin secreto configurado | `SIGESMED_MP_WEBHOOK_SECRET` vacío y flag en `false` | `POST /pagos/mercadopago/webhook` sin firma | Rechazar con `401 Unauthorized` (*fail-closed*) | `validarFirmaWebhook` retorna `false` (`MercadoPagoServiceTest`) y E2E retorna **`401`** | **Aprobado** |
| **CN-PAG-007** | Pagos en Portal Administrador | Rol `ADMINISTRADOR` en `/administrador/pagos` | Frontend llama `GET /administrador/transacciones` (y recepción mantiene `/recepcionista/transacciones`) | `200 OK` admin, `403` recepción/paciente/doctor, `401` anónimo; `/recepcionista/**` sigue `403` para admin | Verificado en `AdminPagosControllerTest`, `RecepcionPagosControllerTest`, `ng test` (`11/11`) y E2E (`200`, `403`) | **Aprobado** |
| **CN-PAG-008** | Flag dev webhook sin firma | `sigesmed.mp.permitir-webhook-sin-firma=true` sin secreto | `validarFirmaWebhook` en modo local | Permite validar en desarrollo local explícito | `assertTrue` verificado en `MercadoPagoServiceTest` | **Aprobado** |
| **CN-PAG-009** | Detalle transacción admin | Rol `ADMINISTRADOR` autenticado | `GET /administrador/transacciones/1` y `/999` | `200 OK` existente, `404` inexistente | Verificado en `AdminPagosControllerTest` y E2E (`404` en `/999999`) | **Aprobado** |
| **CN-INT-001** | RENIEC (`ReniecService`) | `MockRestServiceServer` + prueba live con `.env` | `consultar("72050729")`, DNI inválido, sin token, timeout | Éxito + género; `IllegalArgumentException`; fallback sin romper | `ReniecServiceTest` (`5/5`) y E2E (`200 apisperu MASCULINO`) | **Aprobado** |
| **CN-INT-002** | Feriados Nager.Date (`FeriadosService`) | `MockRestServiceServer` 200 y luego 500 | `obtenerFeriados(2026)` x2 y `2027` error | 1 llamada HTTP por caché; 14 feriados respaldo | `FeriadosServiceTest` (`2/2`) | **Aprobado** |
| **CN-INT-003** | RxNorm (`RxNormService`) | `MockRestServiceServer` + prueba live | `buscar("Paracetamol")`, `"a"`, error | Traduce a `acetaminophen`, filtra `{...}`, lista limpia | `RxNormServiceTest` (`2/2`) y E2E (`200`, 8 presentaciones) | **Aprobado** |
| **CN-INT-004** | Asistente Gemini (`AsistenteService`) | Mock con/sin clave + prueba live con `.env` | `consultar("¿Cuál es el horario?")` | Respuesta Gemini si activo; FAQ local si falla/sin clave | `AsistenteServiceTest` (`3/3`) y E2E (`200 Gemini Flash activo=True`) | **Aprobado** |
| **CN-INT-005** | Seguridad estado integraciones | Rol `ADMINISTRADOR` y `PACIENTE` | `GET /administrador/integraciones/estado` | `200` solo Admin con 8 items, sin secretos | `200` (8 items), sin claves en payload, `403` Paciente | **Aprobado** |
| **CN-REP-001** | Reportes HU12 (`FarmaciaAdminController`) | Rol `ADMINISTRADOR` con citas dentro y fuera de rango | `GET /administrador/reportes/resumen` con y sin fechas | Conteos globales y filtrados exactos | `FarmaciaAdminControllerTest` y E2E (`total=10, atendidas=2, ausencias=2`) | **Aprobado** |
| **CN-REP-002** | Reportes rango inválido | Rol `ADMINISTRADOR` | `GET /reportes/resumen` y `/citas.xlsx` con `desde > hasta` | `400 Bad Request` | `400 Bad Request` en MockMvc y E2E real | **Aprobado** |
| **CN-REP-003** | Exportación Excel HU12 | Rol `ADMINISTRADOR` | `GET /administrador/reportes/citas.xlsx` | `.xlsx` válido con hoja `Citas SIGESMED` | MockMvc POI `XSSFWorkbook` y E2E (`4235B`, firma `PK`) | **Aprobado** |
| **CN-REP-004** | Reportes autorización | `DOCTOR`, `PACIENTE` y anónimo | `GET /reportes/resumen` y `/citas.xlsx` | `403` y `401` | Verificado en `FarmaciaAdminControllerTest` | **Aprobado** |
| **CN-REP-005** | Rendimiento reportes en BD (BUG-06) | Citas dentro y fuera de rango en repositorio | `resumenReportes` y `exportarExcel` | Filtra con `CitaRepository.findForReportBetween` (`JOIN FETCH`), nunca `findAll()` | `verify(citaRepo, never()).findAll()` + consulta JPQL real en PostgreSQL E2E | **Aprobado** |
| **CN-MIG-001** | Migración Flyway V1–V6 | Esquema temporal limpio en PostgreSQL 17.11 | `Flyway.migrate()` con `classpath:db/migration` | 6 migraciones, 20 tablas y 5 medicamentos semilla | 6 migraciones, 20 tablas y `MED-001..MED-005` exactos | **Aprobado** |
| **CN-FE-001** | Frontend Sprint 4 (`ng test`) | Karma + ChromeHeadless | Probar `.ics`, Google Calendar, recetas/farmacia/familiares/pagos admin | `11 de 11 SUCCESS` | `11 de 11 SUCCESS` (`1.185 secs`) | **Aprobado** |

---

## 4. Registro de Bugs y Hallazgos (Todos Cerrados)

| ID | Severidad | Archivo | Causa raíz | Estado |
|---|---|---|---|---|
| **BUG-01** | Crítica (IDOR) | `DoctorClinicoController.java`, `IntegracionesController.java` | Faltaba validar pertenencia del médico en `/consultas/{citaId}`, `/recetas` y `/recetas/{id}/pdf`. | **Corregido** (`c49f756`) |
| **BUG-02** | Alta | `GlobalExceptionHandler.java` | Sin handler para `ResponseStatusException`/`IllegalArgumentException` → HTTP 500. | **Corregido** (`c49f756`) |
| **BUG-03** | Media | `DoctorClinicoController.java` | `POST /doctor/recetas` aceptaba recetas sin ítems. | **Corregido** (`c49f756`) |
| **BUG-04** | Media | `FarmaciaAdminController.java` | `POST /medicamentos` no validaba código duplicado → 409. | **Corregido** (`c49f756`) |
| **BUG-05** | Baja | `FarmaciaAdminController.java` | Reportes no rechazaban `desde > hasta` → 400. | **Corregido** (`c49f756`) |
| **BUG-07** | Media (Seguridad) | `MercadoPagoService.java:150` | `validarFirmaWebhook` retornaba `true` (*fail-open*) con `webhookSecret` vacío. | **Corregido** (`b764cbb`): retorna `false` por defecto; solo permite con `sigesmed.mp.permitir-webhook-sin-firma=true` (local dev). |
| **BUG-08** | Media (FE/BE) | `AdminPagosController.java`, `role-portal.component.ts` | Portal Admin llamaba a `/recepcionista/transacciones` recibiendo `403`. | **Corregido** (`ebb98d1`): endpoint propio `/administrador/transacciones` y ruta `/administrador/pagos`. |
| **BUG-06** | Media (Rendimiento) | `FarmaciaAdminController.java`, `CitaRepository.java` | `exportarExcel` y `resumenReportes` ejecutaban `citaRepo.findAll()` en memoria. | **Corregido** (`e48f768`): consulta JPQL `findForReportBetween` con `JOIN FETCH`. |

---

## 5. Revisión de Pantallas Sprint 4 (Paso 4)

| Portal / Pantalla | Ruta frontend | Endpoints consumidos | Hallazgos (datos fijos / rutas / roles) |
|---|---|---|---|
| **Doctor — Consulta clínica** | `/doctor/consulta/:id` | `GET`/`PUT /doctor/consultas/{id}`, `GET /integraciones/dni/{dni}` | Conectado al backend con verificación de rol `DOCTOR` y pertenencia. Sin datos mock. |
| **Doctor — Emitir receta** | `/doctor/recetas` | `GET /doctor/medicamentos-stock`, `GET /medicamentos/rxnorm`, `POST /doctor/recetas`, `GET /recetas/{id}/pdf` | Conectado; búsqueda combinada stock local + RxNorm y generación PDF real. Sin datos mock. |
| **Paciente — Mi familia** | `/paciente/familia` | `GET`/`POST /pacientes/familiares`, `DELETE /pacientes/familiares/{id}` | Conectado al backend con validación DNI 8 dígitos. Sin datos mock. |
| **Paciente — Historial, Recetas, Ticket y Calendario** | `/paciente/historial`, `/paciente/citas`, `/paciente/citas/:id` | `GET /pacientes/recetas`, `GET /recetas/{id}/pdf`, `GET /citas/{id}/ticket.pdf` + `.ics` / Google Calendar local | Todo conectado a API real + descarga cliente `.ics` y Google Calendar URL. |
| **Paciente — Checkout Pago** | `/citas/:id/pago` | `POST /pagos/mercadopago/preferencia`, `GET /pagos/mercadopago/verificar` | Botón Mercado Pago Sandbox real arriba; mantiene debajo un simulador visual demostrativo (`TARJETA`/`YAPE`/`PLIN`) con monto fijo visual (`S/ 35` servicio, `S/ 40` consulta) pensado para demos sin checkout real. |
| **Admin — Farmacia** | `/administrador/farmacia` | `GET`/`POST /administrador/medicamentos`, `PUT /administrador/medicamentos/{id}`, `GET /administrador/recetas-recientes`, `GET /medicamentos/rxnorm` | Conectado. Observación menor: la UI expone creación y botón rápido `+ Reponer (10)` (usa `PUT`), mientras la edición completa de nombre/precio está implementada en backend `PUT /medicamentos/{id}` sin modal dedicado en UI. |
| **Admin — Reportes** | `/administrador/reportes` | `GET /administrador/reportes/resumen`, `GET /administrador/reportes/citas.xlsx` | **Corregido** (`d573b1e`): etiqueta `Canceladas / No asistió` alineada a `No asistió (ausencias)` para reflejar exactamente el conteo de `NO_ASISTIO`. |
| **Admin — Pagos** | `/administrador/pagos` | `GET /administrador/transacciones`, `GET /pagos/mercadopago/verificar`, `GET /citas/{id}/ticket.pdf` | **Corregido (BUG-08)** (`ebb98d1`): antes llamaba a `/recepcionista/transacciones` (`403`) y no tenía entrada en `administrador.routes.ts`. Ahora operativo. |
| **Admin — Integraciones y Policlínico** | `/administrador/integraciones`, `/administrador/policlinico` | `GET /administrador/integraciones/estado`, `GET /integraciones/dni/{dni}` | `/administraciones` en vivo sin exponer claves; `/administrador/policlinico` muestra ficha institucional estática informativa de solo lectura (teléfonos, correo y dirección de la sede, sin CRUD necesario). |
| **Recepción — Pagos** | `/recepcionista/pagos` | `GET /recepcionista/transacciones`, `GET /pagos/mercadopago/verificar`, `GET /citas/{id}/ticket.pdf` | Conectado con rol `RECEPCIONISTA`. Sin datos mock. |

---

## 6. Prueba Manual E2E de Punta a Punta (Paso 5)

Ejecutada con backend local en `http://127.0.0.1:8081` (perfil `dev` contra PostgreSQL 17.11) y frontend Angular en `http://localhost:4200` (`GET http://localhost:4200` → `HTTP 200`, `app-root=True`).

| Flujo | Descripción probada | Resultado real observado | Estado |
|---|---|---|---|
| **1. Doctor consulta** | Login Doctor (`62948173`), `GET /doctor/consultas/51`, `PUT` con `finalizar:true` | `GET=200`, `PUT=200 (finalizada=True)`, cita #51 pasó a `ATENDIDA` | **OK** |
| **IDOR cruzado** | Doctor intenta `GET`/`PUT /doctor/consultas/50` y `POST /doctor/recetas` sobre cita ajena #50 | `GET=403`, `PUT=403`, `POST_RECETA=403` | **OK** |
| **2. Doctor receta** | Stock local (`5` meds), búsqueda RxNorm `Paracetamol` (`8` items), `POST /doctor/recetas` con 2 ítems | `stock=200(5)`, `rxnorm=200(8)`, `emitir=200 (id=1, estado=EMITIDA)` | **OK** |
| **3. Paciente receta y PDFs** | Login paciente nuevo, `GET /pacientes/recetas`, descarga PDF receta y PDF ticket | `misRecetas=200(1)`, `recetaPdf=200 (2447B, %PDF-)`, `ticketPdf=200 (2639B, %PDF-)` | **OK** |
| **4. Paciente familiares** | Agregar familiar DNI `"73334444"`, listar y eliminar | `POST=200 (id=2)`, `GET=200 (1)`, `DELETE=200 (ok=True)` | **OK** |
| **5. Admin farmacia + reportes** | Crear medicamento stock `0`, editar stock `10` y `25`, resumen, rango inválido y Excel | `POST=200(AGOTADO)`, `PUT 10=200(STOCK_BAJO)`, `PUT 25=200(DISPONIBLE)`, `resumen=200`, `rangoInv=400`, `citas.xlsx=200 (4235B, PK)` | **OK** |
| **6. Admin transacciones** | `GET /administrador/transacciones`, `/999999` y comprobar `/recepcionista/transacciones` bloqueado | `adminTx=200(1)`, `adminTx404=404`, `recepTxAsAdmin=403` | **OK** |
| **7. Mercado Pago Sandbox** | Preferencia sandbox real y rechazo webhook sin firma | `POST /pagos/mercadopago/preferencia` → `200 (configurado=True, preferenceId generado)`; `POST /webhook` sin firma → **`401 Unauthorized`**. Checkout interactivo con tarjeta de prueba + recepción real de webhook externo hacia `localhost`: **no probado** (requiere túnel HTTPS público y `SIGESMED_MP_WEBHOOK_SECRET` de MP; no se simuló). | **Parcial (checkout externo no probado)** |
| **8. RENIEC y Asistente** | Credenciales cargadas en `.env` local: consulta DNI `72050729` y consulta asistente IA | `GET /integraciones/dni/72050729` → `200 (fuente=apisperu, genero=MASCULINO)`; `POST /asistente/consultar` → `200 (fuente=Gemini Flash · SIGESMED, geminiActivo=True)` | **OK** |

---

## 7. Qué NO se pudo probar y por qué

1. **Pago completo con tarjeta en Checkout Pro + retorno real de webhook de Mercado Pago en `localhost`:** Aunque se creó la preferencia sandbox real (`configurado=True`) y se comprobó el rechazo `401` ante webhook sin firma, completar el checkout externo con tarjeta y recibir el webhook real de Mercado Pago requiere exponer `localhost:8081` mediante un túnel HTTPS público y definir `SIGESMED_MP_WEBHOOK_SECRET`; no se simuló manualmente conforme a las instrucciones.
2. **Pruebas automatizadas contra internet real:** Todas las pruebas `JUnit`/`MockRestServiceServer` siguen sin salida a internet (Regla 2); las llamadas reales a `apisperu`, `RxNorm` y `Gemini` se validaron en el paso manual con las variables locales de `.env`.
3. **Suite `@Tag("integration")` (`CitaConcurrenciaIntegrationTest`, 2 pruebas):** Excluida por defecto en `pom.xml` porque requiere `SIGESMED_TEST_DB_URL` dedicada separada de la base de desarrollo.
4. **`mvn clean` sobre `backend/target`:** En Windows con el IDE abierto, `maven-clean-plugin` no pudo eliminar el directorio `backend/target/classes/com/sigesmed/api/service/integracion` por bloqueo de archivo del Language Server Java; se eliminaron todos los `.class` y `jacoco.exec` antes de ejecutar `mvn verify -f backend/pom.xml`, recompilando íntegramente las 108 clases principales y 30 de prueba.

---

## 8. Hardening de Seguridad, Concurrencia, BD y Playwright Multi-Rol (`fix/sprint4-hardening`)

- **Rama:** `fix/sprint4-hardening` (derivada de `fix/sprint4-cierre`; `master` `c3f9571` y tag `avance3-entrega-final` `8a7991a` sin modificar).

### 8.1 Controles y Pruebas Implementadas

| Área | Cambios aplicados | Verificación real | Resultado |
|---|---|---|---|
| **1. DNI público (`GET /api/v1/integraciones/dni/*`)** | `DniRateLimiter` (10 req/min por IP → `429`), respuesta minimizada `DniPublicResponse` (`nombres`, `apellidoPaterno`, `apellidoMaterno`), validación `^[0-9]{8}$` (`400`) y sin registro de DNI completo en logs (`4fa3eeb`). | `IntegracionesControllerTest` + `Sprint4RoleAuthorizationTest` (`9/9`): 10 consultas pasan y la 11.ª retorna `429`. | **Aprobado** |
| **2. Matriz autorización, IDOR y CSRF** | Cierre de **BUG-09** (IDOR en `GET /pagos/mercadopago/verificar` para `PACIENTE` ajeno → `403`, `MercadoPagoService.verificarYRegistrarPagoParaUsuario`) + `AuthorizationMatrixTest` (todos los endpoints × 5 roles, IDOR entre mismos roles en rutas `{id}` → `403`/`404` y falta de CSRF → `403`) (`b711686`). | `AuthorizationMatrixTest` (`36/36`), `IntegracionesControllerTest` + `MercadoPagoServiceTest` (`52/52`). | **Aprobado** |
| **3. Entradas extremas, Excel/PDF/HTML** | Handlers en `GlobalExceptionHandler` (`400`/`404`/`405`/`415`, cero `500`), límites de tamaño/rango en controladores Sprint 4, sanitización de fórmulas Excel (`=`, `+`, `-`, `@`, `\t`, `\r` prefijadas con `'`) en `DocumentoExportService` y escape en PDF/DOM (`d4e36fa`). | `InputValidationFuzzTest` + `DocumentoExportServiceTest` + suites de controladores (`79/79`, **0 HTTP 500**). | **Aprobado** |
| **4. Concurrencia e idempotencia** | Bloqueo `findByIdForUpdate` + rechazo `409` en citas ya pagadas + caché/reutilización idempotente de preferencia pendiente en doble clic (`MercadoPagoService`); unicidad `external_id` con manejo `DataIntegrityViolationException`; rechazo `409` ante receta idéntica reenviada en la misma cita permitiendo recetas con contenido distinto (`DoctorClinicoController`) (`3bc8378`). | `ConcurrencyAndIdempotencyTest` + `CitaConcurrenciaIntegrationTest` (`-Pintegration` contra PostgreSQL 17.11 en esquema temporal: 2 hilos simultáneos → 1 gana, 1 recibe `409`). | **Aprobado** |
| **5. Migración Flyway V6 (limpia y sobre V1–V5)** | `FlywayMigrationV6Test` verifica V1→V6 desde cero (6 migraciones, 20 tablas, 5 medicamentos) **y** V1→V5 con datos previos (`usuario`, `doctor`, `paciente`, `horario`, `pago`, `cita`) actualizados a V6 preservando integridad e insertando FK en `consulta_clinica`, `familiar_paciente` y `pago_transaccion`. | `FlywayMigrationV6Test` (`2/2` en PostgreSQL 17.11 sobre esquemas temporales eliminados al terminar). | **Aprobado** |
| **6. Navegador real (Playwright)** | Corregido **BUG-10** (`RolePortalComponent`: `readonly navigation` en constructor + `trackByNavKey`). Suite `frontend/e2e/sprint4.spec.ts` ejecutada haciendo clic en la UI para los 4 roles (PACIENTE, RECEPCIONISTA, ADMINISTRADOR, DOCTOR) + verificación de escape XSS en DOM (`c85eea0`). | `chrome-desktop` (`1280x800`, 1.9m), `chrome-mobile` (`375x812`, 2.1m), `firefox-desktop` (`1280x800`, 2.6m): **3/3 passed**, **0 errores de consola**, **0 `pageerror`**, **0 respuestas `>= 400`**. | **Aprobado** |
| **7. Calidad, auditorías y secretos** | `mvn verify`, `ng build --configuration production`, `ng test` (Karma), `npm audit --json`, `dependency-check-maven` y escaneo de secretos en árbol de trabajo + `git log --all`. | Ver sección 8.2. | **Parcial (`dependency-check` sin NVD API key)** |
| **8. Mercado Pago tarjeta y webhook real** | Sin simulación artificial; requiere túnel HTTPS público (`ngrok`) y `SIGESMED_MP_WEBHOOK_SECRET`. | No ejecutado por ausencia de túnel HTTPS público ni secreto webhook en el entorno. | **`no probado`** |

### 8.2 Evidencia de Calidad, Cobertura, Auditorías y Secretos

- **Backend (`mvn clean verify -f backend/pom.xml` → fallback `.class`/`jacoco.exec` + `mvn verify`):**
  - Nota: `mvn clean` falló por bloqueo de directorio del Language Server en Windows (`backend\target\classes\com\sigesmed\api\config`); se eliminaron `.class` y `jacoco.exec` y `mvn verify` recompiló `109` clases principales y `33` de prueba.
  - **`mvn verify` (sin `-Pintegration`):** `Tests run: 284, Failures: 0, Errors: 0, Skipped: 0` (`BUILD SUCCESS`, 02:35 min).
  - **`-Pintegration` (`CitaConcurrenciaIntegrationTest`):** `Tests run: 2, Failures: 0, Errors: 0, Skipped: 0` (esquema temporal PostgreSQL 17.11 limpio). **Total backend: 286 pruebas.**
  - **JaCoCo (`backend/reports/jacoco/jacoco.csv`, 105 clases):** **Líneas `90,48 %` (`2129/2353`)** (objetivo ≥ 85 %), Ramas `68,19 %` (`791/1160`), Instrucciones `90,44 %`, Métodos `84,70 %`.
- **Frontend (`ng build --configuration production` & `ng test`):**
  - Build producción: **`0` errores** (`Initial total: 487.20 kB`, `52.579 s`).
  - Karma (`ChromeHeadless`): **`11 de 11 SUCCESS`** (`0.825 s`).
- **Auditoría de dependencias (`npm audit --json`):**
  - Total: **63 vulnerabilidades** (`4` críticas, `22` altas, `32` moderadas, `5` bajas).
  - Críticas (4): `cross-spawn`, `piscina`, `tar`, `websocket-driver`.
  - Altas notables (22): `@angular/core`, `@angular/common`, `@angular/router`, `@angular/compiler` (XSRF protocol-relative / i18n XSS en rama Angular 17.3 LTS, mitigado en SIGESMED porque la API usa rutas relativas propias `/api/v1` y no usa plantillas i18n dinámicas), y dependencias de desarrollo (`@angular-devkit/build-angular`, `@angular/cli`, `vite`, `webpack-dev-server`, `http-proxy-middleware`, `ws`, `cacache`, `postcss`, `serialize-javascript`, `picomatch`, `tmp`).
- **OWASP `dependency-check` (`mvn org.owasp:dependency-check-maven:check`):**
  - **`no probado`** — Falló tras `25.0 s` con `NvdApiException: Invalid API Key, length of 0 too short` / `NoDataException` (la versión `13.0.0` exige definir `-DnvdApiKey=...`).
- **Escaneo de secretos (`git grep` + `git log --all -G`):**
  - Patrones buscados: `APP_USR-`, `AIza`, `TEST-...`, `Bearer `, JWT (`eyJ...`), `pooler.supabase.com` y JDBC no local en historial completo y archivos rastreados: **`0` coincidencias / secretos expuestos**.

### 8.3 Bugs Adicionales Detectados y Cerrados en Hardening

| ID | Severidad | Componente | Descripción y corrección |
|---|---|---|---|
| **BUG-09** | Crítica (IDOR) | `MercadoPagoService.java`, `IntegracionesController.java` | `GET /api/v1/pagos/mercadopago/verificar` permitía a cualquier `PACIENTE` consultar `paymentId` de otra cuenta y disparar el registro del pago. Corregido en `b711686` validando propiedad de `Cita` (`403 Forbidden` o `404 Not Found` si no hay cita asociada). |
| **BUG-10** | Media (UI Angular) | `role-portal.component.ts`, `role-portal.component.html` | `get navigation()` devolvía un arreglo nuevo en cada ciclo de detección de cambios sin `trackBy`; al desenfocar filtros (`#admin-doc-search`), Angular recreaba los nodos `<a routerLink>` del menú lateral y se perdía el clic del usuario. Corregido en `c85eea0` con `readonly navigation` en constructor + `trackByNavKey`. |

---

## 9. Procedimiento SQL de Reversión (Rollback de Migración `V6`)

Si necesitas revertir `V6__modulos_clinicos_y_apis.sql` tras haberla aplicado (respetando el orden inverso de claves foráneas):

```sql
BEGIN;

DROP TABLE IF EXISTS pago_transaccion CASCADE;
DROP TABLE IF EXISTS familiar_paciente CASCADE;
DROP TABLE IF EXISTS receta_item CASCADE;
DROP TABLE IF EXISTS receta CASCADE;
DROP TABLE IF EXISTS consulta_clinica CASCADE;
DROP TABLE IF EXISTS medicamento CASCADE;

DELETE FROM flyway_schema_history WHERE version = '6';

COMMIT;
```

> **Advertencia:** Ejecuta el rollback solo tras respaldar las tablas nuevas si ya existen registros en producción (`pg_dump -t medicamento -t consulta_clinica -t receta -t receta_item -t familiar_paciente -t pago_transaccion ...`), ya que `DROP TABLE` elimina los datos del Sprint 4 manteniendo intactas las tablas de `V1`–`V5`.

---

## 10. Guía Manual Paso a Paso — Mercado Pago Sandbox con Tarjeta y Webhook Real (`no probado`)

1. **Instalar/iniciar túnel HTTPS público hacia el backend (`8081`):**
   ```powershell
   ngrok http 8081
   ```
   Anota la URL HTTPS generada (ej. `https://<subdominio>.ngrok-free.app`).
2. **Configurar variables de entorno reales (sin guardarlas en Git):**
   - `SIGESMED_MP_ACCESS_TOKEN`: token *Sandbox* (`APP_USR-...` de tu aplicación de pruebas en Mercado Pago Developers).
   - `SIGESMED_MP_WEBHOOK_SECRET`: clave secreta generada en **Tus integraciones → Webhooks → Modo pruebas** en el panel de Mercado Pago.
   - `SIGESMED_MP_PERMITIR_WEBHOOK_SIN_FIRMA=false` (mantener cerrado).
3. **Registrar la URL de notificación en Mercado Pago Developers:**
   - URL: `https://<subdominio>.ngrok-free.app/api/v1/pagos/mercadopago/webhook`
   - Evento: **`payment`** (Pagos).
4. **Ejecutar flujo real:**
   - Iniciar backend (`mvn -f backend/pom.xml spring-boot:run`) y frontend (`npm --prefix frontend start`).
   - Iniciar sesión como `PACIENTE`, reservar una cita y hacer clic en **Ir a Mercado Pago Sandbox →**.
   - Pagar en Checkout Pro Sandbox usando la tarjeta de prueba **APRO** de Mercado Pago Perú.
   - Verificar en `ngrok` / logs del backend la llegada de `POST /api/v1/pagos/mercadopago/webhook` con cabeceras `x-signature` y `x-request-id` respondiendo `HTTP 200`, comprobar que la cita pasó a **`CONFIRMADA`** y que existe una única fila `APROBADO` en `pago_transaccion` y `pago`.

---

## 11. Cierre Final QA, Seguridad, Cobertura, Carga y E2E (`fix/sprint4-final`)

Ejecutado tras `fix/sprint4-hardening` (`5215fc4`). Todo valor numérico proviene de ejecución real de comandos sobre código/entorno local sin alterar `master` (`c3f9571`) ni el tag `avance3-entrega-final` (`8a7991a`).

### 11.1 Auditoría y Parches de Dependencias

| Área | Antes | Después | Estado / Plan Mayor |
|---|---|---|---|
| **Frontend `npm audit` (total)** | `63` (`4` crit, `22` high, `32` mod, `5` low) | `58` (`3` crit, `19` high, `32` mod, `4` low) | Parcheado con `npm audit fix` (no forzado) + Angular `17.3.12`/`17.3.17`. |
| **Frontend `npm audit --omit=dev` (producción)** | `8` (`0` crit, `4` high, `4` mod, `0` low) | `8` (`0` crit, `4` high, `4` mod, `0` low) | Remanentes en `@angular/{core,common,compiler,router,animations,forms,platform-browser*}`: requieren salto mayor a Angular 20–22 (no aplicado en Sprint 4 para evitar breaking changes). |
| **Plan de actualización Angular 17 → 20+** | — | Documentado | 1) Rama dedicada; 2) `ng update @angular/core@18 @angular/cli@18`, luego 19 → 20; 3) Migrar control flow y verificar RxJS/Zone/Karma/Playwright. |
| **Backend (`pom.xml`)** | Boot `3.5.3`, `openpdf 2.0.3`, `zxing 3.5.3`, `poi-ooxml 5.3.0` | Boot `3.5.16` (Tomcat `10.1.55`, Spring Security `6.5.11`, Jackson `2.21.4`), `openpdf 2.0.6`, `zxing 3.5.4`, `poi-ooxml 5.4.1` | Compilado y verificado en suite completa. |
| **OWASP `dependency-check`** | `no probado` (sin `NVD_API_KEY`) | `no probado` | Sin variable `NVD_API_KEY` en el entorno. |

### 11.2 Cobertura JaCoCo (≥ 80 % Ramas)

| Métrica / Clase | Antes (`fix/sprint4-hardening`) | Después (`fix/sprint4-final`) |
|---|---|---|
| **Global Ramas** | `68,19 %` (`791/1160`) | **`80,07 %` (`956/1194`)** |
| **Global Líneas** | `90,48 %` (`2129/2353`) | **`93,46 %` (`2274/2433`)** |
| **Global Instrucciones / Métodos** | `90,44 %` / `84,70 %` | **`93,63 %` / `86,82 %`** |
| `AsistenteService` | `73,8 %` ramas (`31/42`) | **`92,9 %` ramas (`39/42`) · `100,0 %` líneas (`53/53`)** |
| `DocumentoExportService` | `77,1 %` ramas (`37/48`) | **`89,1 %` ramas (`41/46`) · `94,7 %` líneas (`126/133`)** |
| `FarmaciaAdminController` | `65,1 %` ramas (`56/86`) | **`88,4 %` ramas (`76/86`) · `100,0 %` líneas (`62/62`)** |
| `ReniecService` | `51,6 %` ramas (`33/64`) | **`87,5 %` ramas (`56/64`) · `98,5 %` líneas (`65/66`)** |
| `MercadoPagoService` | `65,3 %` ramas (`81/124`) | **`84,7 %` ramas (`105/124`) · `96,2 %` líneas (`152/158`)** |
| `DoctorClinicoController` | `70,2 %` ramas (`59/84`) | **`83,3 %` ramas (`70/84`) · `98,1 %` líneas (`104/106`)** |

### 11.3 Hardening de Seguridad Adicional

- **Cabeceras HTTP (`SecurityConfiguration`):** `Content-Security-Policy: default-src 'none'; frame-ancestors 'none'; base-uri 'none'`, `X-Frame-Options: DENY`, `X-Content-Type-Options: nosniff`, `Referrer-Policy: no-referrer`, `Permissions-Policy: geolocation=(), microphone=(), camera=()`, y `Strict-Transport-Security: max-age=31536000 ; includeSubDomains` activo en perfil `prod`.
- **Cookies & CORS:** `XSRF-TOKEN` con `SameSite=Lax`, `httpOnly=false`, `Secure=true` en `prod`; cookie de sesión `http-only=true`, `same-site=lax`, `secure=true` en `application-prod.properties`. CORS restringido a `${sigesmed.frontend-origin}`. Endpoints `/actuator/**`, `/swagger-ui/**`, `/v3/api-docs`, `/h2-console` bloqueados (`401`/`403`/`404`).
- **Errores y logs:** `GlobalExceptionHandler` sin stack traces ni mensajes SQL; prueba estática confirma 0 logs de datos clínicos/contraseñas/tokens de integración.
- **Rate-limit login por IP + política de contraseñas:** `LoginRateLimiter` (`10` fallas/min por IP → `429`), política `8..18` caracteres con letra y número validada en backend (`RegistroPacienteRequest`, `RestablecerRequest`, `AuthService`) y frontend (`RegisterComponent`, `ResetComponent`). Verificado con `SecurityHardeningTest` (`8/8`), `SecurityHardeningProdTest` (`1/1`), `AuthServiceTest` (`15/15`), `LoginRateLimiterTest` (`1/1`).

### 11.4 Rendimiento, Cero N+1, Índices `V7` y Prueba de Carga (5,000 Citas)

- **Consultas sin N+1:** Agregado `JOIN FETCH` en `CitaRepository` (`findPatientCitas`, `findAgenda`, `findByDoctor`), `PagoTransaccionRepository` (`findAllByOrderByCreadoEnDesc`) y `@EntityGraph` en `RecetaRepository`.
- **Índices `V7__indices_rendimiento.sql`:** Índices en `cita(horario_id)`, `cita(estado)`, `pago_transaccion(cita_id)`, `pago_transaccion(creado_en DESC)`, `receta(paciente_id, creado_en DESC)`, `receta(cita_id)`, `receta(creado_en DESC)`, `familiar_paciente(paciente_titular_id)`. Verificado con `FlywayMigrationV6Test` (`2/2`: limpio V1→V7 y upgrade V1–V5→V7 preservando datos).
- **Optimización Excel (`DocumentoExportService`):** Reemplazo de `autoSizeColumn` por `SXSSFWorkbook(200)` + anchos fijos; `PerformanceAndQueryCountTest` genera 5,000 filas en `< 2000 ms`.
- **Prueba de carga local (`scripts/load-test-sprint4.mjs`, esquema aislado `sigesmed_load_test` en PostgreSQL 17.11 `127.0.0.1:5433`):**
  - 50 consultas concurrentes de disponibilidad: **`p50 = 235 ms`**, **`p95 = 267 ms`**, `max = 270 ms`, **`0` errores**.
  - 20 pacientes concurrentes reservando la misma franja: **`1` éxito (`201`)**, **`19` rechazos `409`**, **`0` HTTP `500`**, **`1` fila activa en BD** (`0` duplicados).
  - Reporte con **5,001 citas** en BD: `/reportes/resumen` **`p50 = 126 ms`, `p95 = 201 ms`**; `/reportes/citas.xlsx` **`p50 = 255 ms`, `p95 = 290 ms`** (`173,650 bytes`, cabecera `PK` válida).
  - Conteo Hibernate SQL en endpoints de listados: `paciente_citas=2 selects`, `paciente_recetas=2 selects`, `admin_transacciones=1 select`, `admin_recetas_recientes=1 select`, `doctor_citas=2 selects`, `admin_reportes_resumen=1 select` (**cero N+1**).

### 11.5 Playwright: Resiliencia, Accesibilidad (`axe-core`), Responsive e Integraciones Reales

- **Suite completa Playwright (`npx playwright test`):** **`6 passed, 6 skipped`** (`sprint4.spec.ts` en `chrome-desktop`, `chrome-mobile`, `firefox-desktop` + `resilience-a11y.spec.ts` + `real-integrations.spec.ts`), `0` errores de consola/JS.
- **Resiliencia UI (`resilience-a11y.spec.ts`):** Backend caído (`failed`), HTTP `500` sin stacktrace, timeout lento en DNI RENIEC, pérdida de red manteniendo datos de formulario, redirección a `/login` tras `401`, y bloqueo de doble clic en reserva, Mercado Pago y emitir receta (1 sola petición POST).
- **Accesibilidad y responsive:** Escaneo `AxeBuilder` (`wcag2a`/`wcag2aa`) en los 4 roles con **0 violaciones críticas/graves** tras corregir contraste WCAG en `.sg-notice-bar code` (`_portal-shell.scss`); navegación por teclado (`Tab`/`Enter`) verificada en login, reserva y receta; sin desbordamiento horizontal en `375px`, `768px` y `1280px`.
- **Integraciones reales (`.env`, `real-integrations.spec.ts`):** **RENIEC** (`72050729` → HTTP 200 real), **RxNorm NIH** (`Paracetamol` → 8 resultados, `RXCUI 104906`), **Google Maps** (`<iframe>` visible, 0 errores consola), **Gemini** (`Gemini Flash · SIGESMED`, `geminiActivo=true`, `len=140`; nota: en una ejecución previa con ráfagas continuas cayó una vez a `FAQ SIGESMED` por cuota/timeout transitorio del nivel gratuito), y **Mercado Pago Checkout Pro Sandbox** preferencia real HTTP `200` (`pref_id`).
- **Mercado Pago pago completo con tarjeta + webhook firmado:** **`no probado`** en esa línea base histórica. La verificación local fail-closed del webhook se realiza con [scripts/verify-webhook-local.ps1](scripts/verify-webhook-local.ps1); el pago completo con tarjeta requiere credenciales de prueba y una notificación pública del proveedor.

### 11.6 Bugs Nuevos Detectados y Cerrados

1. **`DevDataInitializer.java` (Alta en primer arranque):** En una base de datos vacía, `seedDemoAccountsIfConfigured()` corría antes de sembrar `DEV-CMP-0001..0036`, dejando sin crear la cuenta demo `DOCTOR` (`62948173`). Movido `vincularDoctorDemo()` después de sembrar médicos.
2. **`_portal-shell.scss` (Accesibilidad WCAG 2AA):** `<code>` dentro de `.sg-notice-bar` heredaba `--bs-code-color` con contraste `4.41:1` (< `4.5:1`). Corregido a `#3D2E05` en negrita (> `11:1`).

### 11.7 Verificación Final Tras Última Edición

- **Backend unitario/MVC (`mvn verify -f backend/pom.xml`):** **`311/311` passed (`Failures: 0, Errors: 0, Skipped: 0`)**.
- **Backend integración (`mvn test -f backend/pom.xml -Pintegration` en esquema temporal local `sigesmed_int_test`):** **`2/2` passed**. **Total backend: `313/313`**.
- **Frontend (`ng build --configuration production` & Karma `ng test`):** Build `0` errores (`25.645 s`), Karma **`11/11 SUCCESS` (`0.813 s`)**.
- **Secretos (`git diff fix/sprint4-hardening..HEAD`):** **`0` coincidencias** de tokens/claves/cadenas de conexión remotas.

---

## 12. Cierre Total DevSecOps, Migración Angular 20, Cobertura y Mercado Pago en Vivo (`fix/sprint4-total`)

Ejecutado desde `fix/sprint4-final` (`c975dda`) en la rama `fix/sprint4-total` sin modificar `master` (`c3f9571`) ni el tag `avance3-entrega-final` (`8a7991a`), sin ejecutar `git push`/`merge`/PR y sin imprimir ni persistir secretos.

### 12.1 Cobertura Backend JaCoCo (Exclusión `DevDataInitializer`, ≥ 85 % Global y ≥ 90 % Críticos)

- **Exclusión documentada en `backend/pom.xml`:** `<exclude>com/sigesmed/api/config/DevDataInitializer*.class</exclude>` en la ejecución `coverage-report`. Justificación: `DevDataInitializer` corresponde exclusivamente a siembra de datos demostrativos en perfil `dev` (`no se ejecuta en prod` ni contiene lógica de negocio o seguridad).
- **Progresión real medida (`backend/reports/jacoco/jacoco.csv`, 104 clases analizadas):**
  - **Línea base `fix/sprint4-final` (sin exclusión):** `80,07 %` ramas (`956/1194`) · `93,46 %` líneas (`2274/2433`).
  - **Con hardening 6b y exclusión de `DevDataInitializer`:** `81,47 %` ramas (`932/1144`) · `93,61 %` líneas (`2167/2315`).
  - **Cierre final (`mvn verify`, 321/321 pruebas):** **`88,99 %` ramas globales (`1018/1144`)** · **`94,56 %` líneas globales (`2189/2315`)**.
- **Cobertura en módulos críticos (seguridad, pagos, receta y autorización, todos ≥ 90 % ramas):**
  - `SecurityConfiguration`: **`100,0 %` ramas (`2/2`)** · `98,73 %` líneas (`78/79`)
  - `SpaCsrfTokenRequestHandler`: **`100,0 %` ramas (`2/2`)** · `100,0 %` líneas (`10/10`)
  - `AuthController`: **`100,0 %` ramas (`22/22`)** · `100,0 %` líneas (`68/68`)
  - `GlobalExceptionHandler`: **`100,0 %` ramas (`12/12`)** · `100,0 %` líneas (`22/22`)
  - `DniRateLimiter`: **`100,0 %` ramas (`10/10`)** · `100,0 %` líneas (`22/22`)
  - `ComprobantePagoResponse`: **`100,0 %` ramas (`10/10`)** · `100,0 %` líneas (`21/21`)
  - `RecepcionPagosController`: **`100,0 %` ramas (`4/4`)** · `100,0 %` líneas (`17/17`)
  - `AdminPagosController`: **`100,0 %` líneas (`6/6`)** *(sin ramificaciones)*
  - `FarmaciaAdminController`: **`97,67 %` ramas (`84/86`)** · `100,0 %` líneas (`62/62`)
  - `AuthService`: **`97,50 %` ramas (`39/40`)** · `97,67 %` líneas (`84/86`)
  - `LoginRateLimiter`: **`94,44 %` ramas (`17/18`)** · `97,37 %` líneas (`37/38`)
  - `DoctorClinicoController`: **`94,05 %` ramas (`79/84`)** · `100,0 %` líneas (`106/106`)
  - `PacienteModulosController`: **`93,75 %` ramas (`30/32`)** · `100,0 %` líneas (`39/39`)
  - `DocumentoExportService`: **`93,48 %` ramas (`43/46`)** · `94,74 %` líneas (`126/133`)
  - `IntegracionesController`: **`93,24 %` ramas (`69/74`)** · `100,0 %` líneas (`88/88`)
  - `MercadoPagoService`: **`91,46 %` ramas (`150/164`)** · `96,53 %` líneas (`195/202`)
- **Ramas decididas sin cubrir y justificación:**
  - `catch (Exception)` de `Mac.getInstance("HmacSHA256")` en `MercadoPagoService.validarFirmaWebhook` (algoritmo garantizado por la JCA estándar en JVM 21).
  - Desbordamiento `preferenciaCache.size() > 1000` en `MercadoPagoService` (guarda defensiva en memoria cuya simulación requeriría 1001 citas/preferencias en un test unitario sin aporte funcional).
  - Ramas defensivas residuales de parámetros nulos ya interceptados por validaciones previas/Bean Validation o estados alternos imposibles de entidad (`Receta` con estado nulo en persistencia).

### 12.2 Migración Angular 17 → 18 → 19 → 20 (`ng update`) y `npm audit`

| Etapa / Commit | Versión `@angular/core` / `cli` | `ng build --configuration production` | Karma (`ng test`) | Playwright |
|---|---|---|---|---|
| **Angular 17 → 18** (`e89dd1e`) | `18.2.14` / `18.2.21` | **0 errores** | **11/11** | **6 passed, 6 skipped, 0 failed** |
| **Angular 18 → 19** (`be4fe05`) | `19.2.25` / `19.2.27` | **0 errores** | **11/11** | **6 passed, 6 skipped, 0 failed** (`--no-hmr`) |
| **Angular 19 → 20** (`9f3aa4a`) | **`20.3.36`** / **`20.3.43`** | **0 errores** | **11/11** | **6 passed, 6 skipped, 0 failed** (`--no-hmr`) |

- **`npm audit` (Antes en Angular 17 → Después en Angular 20.3.36):**
  - **Total (`npm audit`):** `58` (`3` crit, `19` high, `32` mod, `4` low) → **`24` (`1` crit, `3` high, `20` mod, `0` low)** *(100 % en `devDependencies`, tooling CLI/Karma/Playwright)*.
  - **Producción (`npm audit --omit=dev`):** `8` (`0` crit, `4` high, `4` mod, `0` low) → **`0` (`0` crit, `0` high, `0` mod, `0` low)**.

### 12.3 Cobertura Frontend (`ng test --code-coverage`)

- **Línea base → Final:** `11` pruebas (`24,26 %` líneas, `315/1298`) → **`31/31 SUCCESS`** (**`70,85 %` líneas globales `1225/1729`**, `67,76 %` statements `1379/2035`, `54,16 %` branches `507/936`, `62,62 %` functions `367/586`).
- **Desglose en carpetas Sprint 4 (todas ≥ 70 % líneas):**
  - `app/core/integrations`: **`100,00 %`** (`37/37`)
  - `app/core/http` (CSRF e interceptores error/sesión): **`96,15 %`** (`50/52`)
  - `app/features/appointments` (pago / retorno MP): **`90,52 %`** (`86/95`)
  - `app/core/auth` (`roleGuard` y `AuthService`): **`81,81 %`** (`54/66`)
  - `app/features/patient` (familiares, recetas, calendario, botón Pagar): **`79,22 %`** (`267/337`)
  - `app/features/doctor` (consulta clínica y recetas): **`74,02 %`** (`208/281`)
  - `app/features/portal` (farmacia, pagos admin/recepción, reportes): **`70,04 %`** (`421/601`)

### 12.4 Playwright Multi-Navegador (Resiliencia, `axe-core` y Responsive)

- **Ejecución final (`npx playwright test` contra `http://localhost:4200 --no-hmr` y backend `:8081` en esquema PostgreSQL aislado):** **`10 passed, 2 skipped, 0 failed`** (`8.8m`).
- **Cobertura por proyecto:** `resilience-a11y.spec.ts` (resiliencia + WCAG 2A/2AA `axe-core` + teclado + `375px`/`768px`/`1280px`) y `sprint4.spec.ts` ejecutados y aprobados en **`chrome-desktop`**, **`chrome-mobile` (`375px`)** y **`firefox-desktop`**.
- **Justificación de las `2` omitidas:** `real-integrations.spec.ts` solo se ejecuta en `chrome-desktop` (`2` skips esperados en `chrome-mobile` y `firefox-desktop`) para no triplicar consumo de cuota real externa en Gemini / RENIEC / Mercado Pago API; `0` omitidas sin justificar.

### 12.5 Vulnerabilidades del Backend (`osv-scanner` sobre SBOM Maven)

- Al no existir `NVD_API_KEY` en el entorno (`OWASP dependency-check`: **`no probado`**), se generó el SBOM completo de dependencias Maven (`cyclonedx-maven-plugin 2.9.1`, `backend/target/bom.json`) y se analizó con la herramienta gratuita y de código abierto **Google `osv-scanner v2.7.1`** (`Apache-2.0`).
- **Antes (`8e18a12`):** **`24` vulnerabilidades en `8` paquetes** (`7` Critical, `7` High, `10` Medium, `0` Low).
- **Parches aplicados en `backend/pom.xml` (`8e18a12`):** `tomcat.version=10.1.62`, `jackson-bom.version=2.21.9`, `postgresql.version=42.7.15`, `log4j2.version=2.25.6`, `commons-lang3.version=3.19.0` (con `spring-boot-starter-parent 3.5.16`).
- **Después:** **`3` vulnerabilidades en `2` paquetes** (**`2` Critical**, **`0` High**, **`1` Medium**, `0` Low), todas en `spring-webmvc 6.2.19` / `spring-web 6.2.19` (`GHSA-j9f9-w8pj-32f8` SSE fragment rendering, `GHSA-pc63-qcmh-9cmg` XsltView, `GHSA-549f-4rpc-3rw9` JSP `EscapedErrors`). Parche oficial disponible únicamente saltando a rama mayor Spring `7.0.9` / Spring Boot 4; ninguna de esas funcionalidades (JSP/XSLT/SSE fragments) se utiliza en SIGESMED.

### 12.6 Hardening Mercado Pago, Respaldo Gemini y Prueba Manual Checkout Pro en Vivo

- **Hardening webhook y URL de retorno (`39d2716`, TDD):**
  - `MercadoPagoService.validarFirmaWebhook` valida `ts` numérico dentro de ventana **`|skew| <= 300 s`** usando `Clock` inyectable; rechaza cabecera sin `ts`, `ts` no numérico o evento expirado aunque el HMAC `v1` sea válido.
  - `back_urls` usa exclusivamente propiedad fija de servidor `sigesmed.mp.return-url` validada contra lista blanca `sigesmed.mp.allowed-return-hosts` (`localhost,127.0.0.1` en `dev`), nunca valores provenientes del cliente.
- **Respaldo Gemini (`39d2716`):** pruebas deterministas de `429`, `500`/`503` y `SocketTimeoutException` en `AsistenteServiceTest` (`5/5`) garantizan respuesta de respaldo `FAQ SIGESMED` y confirman con `ListAppender` de Logback que la API key nunca aparece en logs.
- **Prueba en vivo Checkout Pro Sandbox (sin túnel):**
  - Cita #1 (`Medicina familiar`, `S/ 40.00`) pagada con cuenta compradora de prueba (`TESTUSER...`) en checkout oficial de Mercado Pago (`Operación #192332534707`).
  - Verificación vía `GET /api/v1/pagos/mercadopago/verificar?paymentId=192332534707`: devolvió `estado=APROBADO`, `citaId=1`.
  - Estado verificado en PostgreSQL (`sigesmed_mp_manual`): **`1` fila `APROBADO`** en `pago_transaccion` (`external_id=192332534707`, `monto=40.00`), **`1` fila `PAGADO`** en `pago` (`metodo=MERCADOPAGO`, `monto=40.00`), y `cita #1` en **`CONFIRMADA`** (`pago_id=1`).
  - Idempotencia comprobada: segunda llamada a `/pagos/mercadopago/verificar?paymentId=192332534707` mantuvo **`1` fila `APROBADO`** en `pago_transaccion` y **`1` fila** en `pago` (`0` duplicados); segundo intento en `/pagos/mercadopago/preferencia` devolvió **`409 Conflict`**.
- **Nuevos bugs detectados en prueba manual y corregidos (`28a7273`):**
  1. **Mercado Pago `initPoint` vs `sandbox_init_point` obsoleto:** el token `APP_USR-...` de `.env` tiene etiqueta `test_user` en `/users/me`, escenario en que `sandbox_init_point` devuelve *"Oh, no, algo anduvo mal."* en Checkout Pro. Corregido en `PaymentDemoComponent` priorizando `res.initPoint || res.sandboxInitPoint`.
  2. **Botón «Pagar» ausente en Portal Paciente:** `Mis citas` y `Ver detalle` (`patient-portal.component.html`) no mostraban acceso directo a `/citas/:id/pago` para citas en `RESERVADA`. Agregado enlace **«Pagar cita» / «Pagar»** condicional a `estado === 'RESERVADA'` + prueba unitaria.

### 12.7 Verificación Final Limpia (Paso 8) y Elementos `no probado`

| Suite / Verificación | Resultado final real tras último cambio |
|---|---|
| `mvn verify -f backend/pom.xml` | **`321/321` aprobadas**, 0 fallos, 0 errores, 0 omitidas · JaCoCo **`88,99 %` ramas / `94,56 %` líneas** (`104` clases) |
| `mvn test -f backend/pom.xml -Pintegration` (`sigesmed_int_final`, PostgreSQL 17.11) | **`2/2` aprobadas** (`V1`–`V7` Flyway OK) · **Total backend: `323/323`** |
| `npm --prefix frontend run build -- --configuration production` | **0 errores** (Angular `20.3.36`) |
| `npm --prefix frontend exec -- ng test --watch=false --browsers=ChromeHeadless --code-coverage` | **`31/31 SUCCESS`** · **`70,85 %` líneas globales** (`≥ 70 %` en las 7 carpetas Sprint 4) |
| `npx playwright test` (3 proyectos con `--no-hmr`) | **`10 passed, 2 skipped, 0 failed`** (`8.8m`; solo `real-integrations.spec.ts` omitida en móvil/Firefox) |

- **Elementos `no probado` explícitos:**
  1. **Entrega externa real del webhook firmado desde servidores de Mercado Pago hacia `localhost`:** requiere túnel HTTPS público (`ngrok`) y `SIGESMED_MP_WEBHOOK_SECRET`; no se expuso el entorno ni se instalaron clientes pagos.
  2. **Retorno automático `back_urls` desde `http://localhost:4200`:** Mercado Pago API descarta URLs `localhost` HTTP en Checkout Pro (`back_urls` vacías en preferencia remota), por lo que la verificación de retorno `/pagos/mercadopago/verificar` se ejecutó directamente con el `paymentId` acreditado `#192332534707`.
  3. **OWASP `dependency-check-maven` con NVD:** **`no probado`** por ausencia de `NVD_API_KEY`; mitigado con escaneo completo SBOM vía **Google `osv-scanner v2.7.1`**.
  4. **Actualización a Spring Boot 4 / Spring 7.0.9** para las 3 CVEs residuales en `spring-webmvc`/`spring-web 6.2.19` (fuera de alcance por ser salto de versión mayor, sin vectores activos en esta API JSON).

### 13. QA local: webhook firmado, línea base y cierre de verificación (2026-12-05)

**Rama:** `fix/sprint4-webhook-local`. Sin push, merge ni PR. Las variables `SIGESMED_TEST_DB_USERNAME` y `SIGESMED_TEST_DB_PASSWORD` se encontraron definidas; se reportó solo su presencia. No se imprimieron ni guardaron credenciales.

#### 13.1 Webhook local y estado de la cita

- **Mercado Pago Sandbox, solo lectura:** `GET /v1/payments/192332534707` devolvió `approved`, `external_reference=1`, `transaction_amount=40`, `currency_id=PEN`. No se inició un cobro ni se modificó el pago remoto.
- **Entorno:** se creó un esquema temporal vacío en `127.0.0.1:5433/sigesmed_test`; Flyway aplicó V1–V7. Se preparó allí la cita `#1` en `RESERVADA`, asociada al paciente/horario con IDs `2` y `22`, especialidad Medicina familiar, `2026-11-12 10:00`, usando datos de paciente ficticios y sin copiar PII. El backend local escuchó en `8081`.
- Se firmaron localmente los avisos con HMAC-SHA256; los casos con secreto fueron 1–6. El modo sin secreto fue el caso 7 con dos variantes (`7a` y `7b`), ocho solicitudes HTTP en total.

| Caso | Resultado HTTP real | Estado final de cita | Tx `APROBADO` / total | Pagos | Resultado |
|---|---:|---|---:|---:|---|
| 1. Firma alterada | `401` | `RESERVADA` | `0 / 0` | `0` | Correcto |
| 2. Firma válida con `ts` de hace 10 min | `401` | `RESERVADA` | `0 / 0` | `0` | Correcto |
| 3. Firma válida con `ts` futuro +10 min | `401` | `RESERVADA` | `0 / 0` | `0` | Correcto |
| 4. Sin `x-signature` | `401` | `RESERVADA` | `0 / 0` | `0` | Correcto |
| 5. Firma válida y `ts` actual | `200` | `CONFIRMADA` | `1 / 1` | `1` | Correcto |
| 6. Repetición del mismo aviso | `200` | `CONFIRMADA` | `1 / 1` | `1` | Correcto; sin duplicados |
| 7a. Backend sin secreto y aviso sin firma | `401` | `RESERVADA` | `0 / 0` | `0` | Correcto |
| 7b. Backend sin secreto y firma arbitraria | `401` | `RESERVADA` | `0 / 0` | `0` | Correcto |

No se detectó un bug nuevo en estos casos. El script lee usuario/contraseña de variables de entorno, restaura `PGPASSWORD`, encuentra `psql.exe` mediante `PATH` o `C:\Program Files\PostgreSQL\*\bin`, y compara tanto la cita como los conteos para detectar duplicados.

#### 13.2 Verificación final solicitada

| Comando | Resultado observado |
|---|---|
| `mvn verify -f backend/pom.xml` | **`321/321` aprobadas**, `0` fallos, `0` errores, `0` omitidas; JaCoCo **`88,99 %` ramas / `94,56 %` líneas**. |
| `mvn test -Pintegration -f backend/pom.xml` (`SIGESMED_TEST_DB_URL` solo durante la ejecución, esquema temporal vacío) | **`2/2` aprobadas**, `0` fallos, `0` errores; Flyway V1–V7 OK. Total backend: **`323/323`**. |
| `npm --prefix frontend run build -- --configuration production` | **Build Angular de producción completado**, código de salida `0`. |
| `ng test --watch=false --browsers=ChromeHeadless` | **No ejecutado** en esta continuación, según la instrucción expresa. |

#### 13.3 Límites y limpieza

- La firma del webhook se generó localmente y el backend verificó el estado consultando el pago ya existente de Sandbox. La **entrega del webhook desde los servidores de Mercado Pago** y el **retorno automático `back_urls`** siguen `no probado`: ambos requieren una URL HTTPS pública, que queda fuera de este flujo local.
- El esquema QA temporal fue eliminado; no quedaron procesos del backend ni listeners en los puertos `8081` y `4200`. La suite `ChromeHeadless` no se reintentó.

### 14. Migración Spring Boot 4 y cierre de vulnerabilidades (2026-12-05)

**Rama:** `chore/spring-boot-4`, basada en `master` (`a19f7fb`). No se hizo push, merge, rebase ni movimiento de tags.

#### 14.1 Línea base reproducida y resultado de escáneres

Se generaron SBOM CycloneDX 1.6 con `cyclonedx-maven-plugin 2.9.1` y se analizaron con `osv-scanner v2.7.1`. OWASP se ejecutó con `dependency-check-maven 13.0.0` y `-Dformat=ALL`. La base NVD local ya descargada se reutilizó (`autoUpdate=false`); no se guardó ni imprimió la clave de NVD. Los reportes y el ejecutable temporal quedaron en `backend/target/`, ignorado por Git.

| Escáner / commit | Componentes o dependencias analizadas | Críticas | Altas | Medias | Bajas | Total |
|---|---:|---:|---:|---:|---:|---:|
| OWASP / `master a19f7fb` | 61 | 7 | 8 | 7 | 1 | **23** |
| OWASP / `chore/spring-boot-4` | 64 | 0 | 0 | 0 | 0 | **0** |
| OSV / `master a19f7fb` | 90 componentes; 2 paquetes afectados | 2 | 0 | 1 | 0 | **3** |
| OSV / `chore/spring-boot-4` | 112 componentes; 0 paquetes afectados | 0 | 0 | 0 | 0 | **0** |

La línea base indicada de 23 coincide con el conteo OWASP reproducido. OSV tiene un catálogo y reglas de conteo distintos; al escanear el mismo SBOM de `master` reportó 3 registros: `CVE-2026-47884`, `CVE-2026-47890` y `CVE-2026-59281`, en `spring-web`/`spring-webmvc 6.2.19`. En la rama Boot 4 no reportó vulnerabilidades.

La línea base OWASP alta/crítica identificó `spring-core 6.2.19` y `spring-security-core 6.5.11`:

| Dependencia en `master` | Severidad OWASP | CVE | Primera versión OSS corregida publicada por Spring | Versión resuelta en Boot 4 |
|---|---|---|---|---|
| `spring-core 6.2.19` | Crítica | `CVE-2026-47884`, `CVE-2026-47890`, `CVE-2026-47891`, `CVE-2026-47892`, `CVE-2026-59313`, `CVE-2026-59283` | Spring Framework `7.0.9` | `7.1.0` |
| `spring-core 6.2.19` | Alta | `CVE-2026-47885`, `CVE-2026-47886`, `CVE-2026-47888`, `CVE-2026-47889`, `CVE-2026-47893`, `CVE-2026-59282` | Spring Framework `7.0.9` | `7.1.0` |
| `spring-security-core 6.5.11` | Crítica | `CVE-2026-59270` | Spring Security `7.0.7` o `7.1.1` | `7.2.0` |
| `spring-security-core 6.5.11` | Alta | `CVE-2026-41707`, `CVE-2026-47841` | Spring Security `7.0.7` o `7.1.1` | `7.2.0` |

Las versiones `spring-core 6.2.20` y `spring-security-core 6.5.12` no se encontraron publicadas en Maven Central. Los avisos oficiales de Spring las clasifican como versiones disponibles solo con Enterprise Support; las correcciones OSS listadas son Framework `7.0.9` y Security `7.0.7`/`7.1.1` ([Framework CVE-2026-47884](https://spring.io/security/cve-2026-47884), [Security CVE-2026-59270](https://spring.io/security/cve-2026-59270)). Boot 4 resolvió versiones posteriores (`7.1.0` y `7.2.0`). La severidad de la tabla es la reportada por OWASP/NVD; algunos avisos de Spring asignan otra severidad al mismo CVE.

#### 14.2 Cambios de migración y ajustes de pruebas

- `backend/pom.xml` actualiza el parent a Spring Boot `4.2.0` y adapta starters/imports de pruebas al nuevo empaquetado.
- `spring.http.converters.preferred-json-mapper=jackson2` conserva Jackson 2 como convertidor JSON preferido de Spring MVC. Los `RestClient` de RENIEC, feriados, Gemini, RxNorm y Mercado Pago usan `tools.jackson.databind.JsonNode` para leer las respuestas de Jackson 3 sin alterar el contrato HTTP.
- No se modificó autorización, validación de firma del webhook ni las aserciones de negocio.
- **Cambios en pruebas:** mecánicos: 18 imports de `@WebMvcTest` movidos al paquete de Boot 4 y un constructor de `NoResourceFoundException` actualizado. Otros: ninguno. No se borraron/desactivaron pruebas ni se cambiaron datos esperados o umbrales.

#### 14.3 Verificación ejecutada

| Comando | Resultado real |
|---|---|
| `mvn clean test-compile` (JDK 21) | `BUILD SUCCESS`; compiló 110 fuentes de producción y 40 de prueba. |
| `mvn verify` (JDK 21) | **321/321** aprobadas; `0` fallos, `0` errores y `0` omitidas. JaCoCo: **94,56 % líneas** y **88,99 % ramas**. |
| `mvn test -Pintegration` con esquema local temporal | **2/2** aprobadas; esquema temporal eliminado al terminar. Total backend comprobado: **323/323**. |
| `scripts/verify-webhook-local.ps1` | **8/8 casos** con los resultados esperados. Firma modificada, firma ausente y timestamps ±10 min rechazados (`401`, cita `RESERVADA`, sin aprobación/transacción/pago); firma válida vigente aceptada (`200`, `CONFIRMADA`, 1 aprobación/transacción/pago); repetición idempotente (`200`, conteos siguen en 1); con secreto ausente se rechazaron tanto el aviso sin firma como el de firma arbitraria (`401`, sin efectos). El proceso del backend recibió el secreto de prueba desde la variable de entorno; no se guardó ni imprimió su valor. La prueba consultó el estado del pago Sandbox existente. |
| Playwright E2E | **10 aprobadas, 2 omitidas, 0 fallidas**. RENIEC, Gemini, RxNorm y Google Maps funcionaron en los escenarios cubiertos; se usaron las llamadas autorizadas para la prueba. |
| Karma / Angular | `ng test --watch=false --browsers=ChromeHeadless`: **31/31 aprobadas**, salida `0` (`TOTAL: 31 SUCCESS`). El parser del runner temporal no reconoció esa variante del resumen y señaló incorrectamente el bloque; el proceso de Karma y sus pruebas sí terminaron correctamente. |
| Carga local: 50 consultas de disponibilidad | **0 errores**; p50 `63 ms`, p95 `73 ms`, máximo `74 ms` (sección 12: `235/267/270 ms`). |
| Carga local: carrera de 20 reservas | **1 creada**, **19 HTTP 409**, **0 HTTP 5xx**, **1 cita activa**; mismo resultado que sección 12. |
| Reportes con 5,011 citas observadas | Resumen: p50 `83 ms`, p95 `92 ms`; Excel: p50 `269 ms`, p95 `274 ms`, `164,824 bytes`, cabecera XLSX válida. En sección 12: resumen `126/201 ms`, Excel `255/290 ms`, `173,650 bytes`. Las mediciones son de corridas locales distintas y no son un benchmark controlado. |
| Arranque con perfil normal (`dev`, predeterminado) | **OK** en puerto `8081`; Flyway V1–V7 aplicadas al esquema aislado y `GET /api/v1/health` devolvió `UP`. |

#### 14.4 Límites del análisis y evidencia

- El reporte OWASP se calculó con la base NVD local existente, sin actualizarla durante esta corrida. El analizador Sonatype OSS Index no estuvo disponible por falta de credenciales de ese proveedor; no afecta el conteo NVD mostrado, pero limita la cobertura del escaneo.
- Los artefactos ignorados por Git se generaron en `backend/target/dependency-check/`, `backend/target/boot4-comparison/`, `backend/target/bom.json` y `backend/target/osv-scanner-current.json`.
- Playwright omitió 2 casos según las condiciones de la suite; los otros 10 pasaron. La comprobación de conteo SQL/N+1 no se repitió en esta corrida porque el backend temporal no tenía captura SQL habilitada.
- La base de datos usó esquemas temporales en `127.0.0.1:5433`; se eliminaron al finalizar. No quedaron procesos escuchando en `8081` ni `4200`, y no quedaron esquemas temporales.
- La verificación cubrió el flujo local del webhook y la consulta de un pago Sandbox ya existente. La entrega automática de un webhook desde Mercado Pago y el retorno `back_urls` siguen sin verificarse localmente porque requieren una URL HTTPS pública; no se abrió ningún túnel.
- No se modificó código de aplicación en esta continuación; esta actualización registra las verificaciones ejecutadas después de la sección 14.3 inicial.

## 15. Pagos integrados y verificación en Render (2026-12-06)

Esta sección describe la implementación actual y reemplaza, para el flujo vigente, las referencias históricas de las secciones 1–14 a Checkout Pro y al formulario visual de pago anterior.

### 15.1 Cambios revisados

- El formulario de tarjeta usa Mercado Pago.js v2 con campos seguros y tokenización en el navegador. El backend recibe el token, calcula el monto y crea el pago con referencia de cita e idempotencia; no recibe PAN, vencimiento ni CVV.
- La configuración pública de tarjeta se entrega desde el backend. En Render debe estar definida `SIGESMED_MP_PUBLIC_KEY`; su valor lo configura el propietario directamente en el servicio y no se guarda en el repositorio.
- Yape y Plin registran `PENDIENTE_VERIFICACION`; la cita sigue reservada hasta que recepción valida el pago en caja. El flujo local Playwright con Plin terminó con la transacción aprobada por recepción y la cita confirmada.
- Se cerraron dos errores JPA observados en navegador: `configuracionPago` mantiene la transacción de lectura mientras valida al titular y calcula el monto; la confirmación de wallet mapea la respuesta dentro de la transacción para mantener cargados cita y paciente.
- Se ajustó CSP para permitir el marco de Google Maps y se desactivó el inline crítico de estilos que violaba CSP. Registro conserva un estado visible del género seleccionado.
- El test de la pantalla de pago falla si encuentra los términos prohibidos en el texto o los atributos renderizados. La búsqueda estática de plantilla, componente y mensajes de pago no encontró coincidencias de interfaz; las coincidencias del selector/ruta `payment-demo` son nombres internos del componente.

### 15.2 Verificación local

| Comando o escenario | Resultado observado |
|---|---|
| `mvn verify -f backend/pom.xml` con JDK 21 | **341/341 aprobadas**, `0` fallos, `0` errores, `0` omitidas. BUILD SUCCESS. |
| JaCoCo (`DevDataInitializer` excluido) | **95.57 % líneas (2,350/2,459) y 89.04 % ramas (1,097/1,232)**; ambos umbrales del proyecto se superan. |
| `mvn test -Pintegration -f backend/pom.xml` | **2/2 aprobadas**. El esquema temporal vacío se creó en `127.0.0.1:5433/sigesmed_test` y se eliminó al terminar. URL, usuario, contraseña y esquema se limitaron al proceso de Maven. |
| Resolución de la conexión de integración | La aplicación tomaba `SIGESMED_DB_USERNAME` y `SIGESMED_DB_SCHEMA` globales. Se mapearon a las variables de prueba solo dentro del proceso, y Flyway y `currentSchema` recibieron el esquema temporal. No se editó `.env`, no se modificaron roles y no se hicieron cambios de código por este asunto. |
| Karma / `npx ng test --watch=false --browsers=ChromeHeadless` | **32/32 aprobadas** fuera del aislamiento. El intento aislado no pudo iniciar ChromeHeadless. |
| `npx ng build --configuration production` | **BUILD completado**, código `0`, con acceso de red para Google Fonts. Advertencias no bloqueantes: `@import` de Sass está obsoleto y el bundle inicial (520.36 kB) excede el presupuesto por 363 bytes. |
| Playwright local | **10 aprobadas, 2 omitidas, 0 fallidas** en Chrome escritorio, Chrome móvil y Firefox. Las omitidas son las llamadas externas en móvil y Firefox. El flujo multirrol local incluye el pago Plin pendiente y su confirmación en recepción. |
| Test de texto de pago | Incluido en Karma; comprueba que el texto y atributos renderizados no contengan los términos prohibidos. |
| `node --check scripts/load-test-sprint4.mjs` | Correcto tras actualizar el fixture de pago a Plin con clave de idempotencia. No se volvió a correr la carga completa de 5,000 citas en esta continuación. |

### 15.3 Verificación en Render

| Escenario | Resultado observado |
|---|---|
| Health API por el rewrite | Después de publicar `3fd1e7c`, `GET /api/v1/health`: **HTTP 200, UP**. |
| Catálogo público | `GET /api/v1/especialidades`: **HTTP 200, 6 especialidades**. |
| Carga ligera posterior al despliegue, health por rewrite, 15 solicitudes concurrentes | **15/15 HTTP 200**, `0` fallos; p50 `400 ms`, p95 `797 ms`, máximo `797 ms`. La medición anterior de 15 solicitudes con concurrencia 3 fue `234/502/529 ms`; esta corrida tuvo mayor latencia, pero ambas son muestras pequeñas, no un benchmark controlado. |
| Playwright remoto posterior al despliegue | Suite completa: **10 aprobadas, 2 omitidas, 0 fallidas** en Chrome escritorio, Chrome móvil y Firefox (16 min). Pasaron integraciones externas en Chrome escritorio, resiliencia y axe-core/teclado/responsive en los tres perfiles, y el flujo multirol con reserva y pago Plin pendiente validado por recepción. Las dos omitidas corresponden a integraciones externas en Chrome móvil y Firefox, según la configuración de la suite. |
| Correcciones al arnés Playwright | El spec de resiliencia ahora prioriza `SIGESMED_RENDER_*_PASSWORD` y mantiene `SIGESMED_DEV_*` como alternativa local. El flujo móvil espera a que la vista protegida y el menú lateral estén listos antes de interactuar. No se cambió la lógica de autenticación ni el menú de la aplicación. |
| ZAP baseline pasivo | No ejecutado: `zap-baseline.py`/`zap.sh` no están instalados y Docker no tiene daemon disponible. |
| Guidepup / NVDA | No ejecutado: Guidepup y NVDA no están instalados. axe-core y teclado sí se validaron en la suite local. |
| Tarjeta / pago remoto | No se ingresó información de tarjeta ni se inició un cobro. No se confirmó la disponibilidad de la clave pública de Mercado Pago configurada en Render. |

### 15.4 Pendientes y límites

- El propietario debe confirmar que `SIGESMED_MP_PUBLIC_KEY` está configurada en Render y hacer una validación de tarjeta en el entorno del proveedor con datos autorizados. No se ingresó ninguna tarjeta ni se validó un cobro o una notificación originada desde Mercado Pago.
- Yape y Plin no tienen proveedor conectado: recepción valida el registro pendiente antes de confirmar la cita.
- ZAP y el lector de pantalla no se ejecutaron porque las herramientas no están instaladas y Docker no dispone del daemon. Se informan como pendientes, no como aprobados.
- No se usaron tarjetas reales ni se modificaron datos clínicos. Las pruebas locales usaron cuentas/datos sintéticos y eliminaron el esquema temporal de integración.

### 15.5 Incidente de Secure Fields y corrección

La verificación de la sección 15.3 **no ejercitó la carga real de los tres campos seguros**: no se ingresó tarjeta ni se inició un pago. El problema se detectó después, en una comprobación manual de Render sobre el commit `8ade420`, cuando el usuario informó que número, vencimiento y CVV no aceptaban escritura.

La reproducción Playwright en Render antes de la corrección confirmó el bloqueo: `connect-src` rechazaba `https://secure-fields.mercadopago.com/` y `https://api-static.mercadopago.com/secure-fields`; el SDK terminaba con `TypeError` al leer `message`. Los tres iframes vacíos medían `156.8 px`. Tras corregir `connect-src`, otra prueba real cargó los tres campos a `44 px` y permitió escribir, pero al completar la tarjeta detectó una violación `script-src-elem` con origen `sdk.mercadopago.com`. Chrome indicó el hash `sha256-6HzVyTiyK0zfehyFWqo6CjAsAtlFZtHla8AcxS5CBH8=`.

Cambios publicados en `deploy/render`:

- `connect-src` añade únicamente `https://secure-fields.mercadopago.com` y restringe `https://api-static.mercadopago.com` al path observado `/secure-fields`.
- `script-src-elem` conserva solo `'self'`, `https://sdk.mercadopago.com` y el hash observado en el error real. `script-src` permanece limitado a `'self'` y `https://sdk.mercadopago.com`. No hay `'unsafe-inline'` ni `*` en las directivas de scripts.
- Los campos envían al SDK `height: 44px` y estilos tipográficos compatibles con la ficha. El iframe recibe una regla global, limitada a `.payment-page`, porque Mercado Pago lo inserta dinámicamente fuera del encapsulado CSS de Angular. La caja queda en 46 px para alinearse con los demás inputs.
- El nombre del titular se puede editar por separado del nombre del paciente, de modo que se pueda probar el escenario `APRO` y usar los datos reales del pagador.
- El servidor Angular local usa un proxy same-origin `/api` hacia `127.0.0.1:8081`; así la regresión local no necesita autorizar puertos de desarrollo en la CSP de producción.
- `style-src` conserva el `'unsafe-inline'` que ya existía. Al quitarlo en una comprobación local, Angular generó violaciones `style-src-elem` y `style-src-attr` en la pantalla de pago; retirarlo sin migrar los estilos inline dejaría la vista sin estilos. Esta excepción no habilita scripts. Eliminarla requiere una revisión aparte de estilos Angular y sus atributos dinámicos.

La documentación pública oficial del [SDK de Mercado Pago para Secure Fields](https://github.com/mercadopago/sdk-js/blob/main/docs/fields.md) describe `fields.create`, sus opciones de estilo (incluyendo `height`) y el montaje en iframes, pero no publica una lista normativa de hosts/directivas CSP ni el hash del script inline. El hash añadido procede del mensaje real de Chrome; no se trata como una garantía de versión futura del SDK. Si Mercado Pago cambia ese contenido, la regresión remota debe fallar y señalar el nuevo hash antes de actualizar la política.

| Verificación | Resultado real |
|---|---|
| `npm run build` | **Completado**. Quedan advertencias existentes de `@import` Sass obsoleto y un exceso de presupuesto del bundle inicial de 529 bytes. |
| `npm run build` | **Completado**. Quedan advertencias existentes de `@import` Sass obsoleto y un exceso de presupuesto del bundle inicial de 529 bytes. |
| Playwright local, `SIGESMED_E2E_MOCK_MP=1` | **1/1 aprobado**. El SDK local simulado; los tres iframes midieron `44 px`, aceptaron tarjeta/vencimiento/CVV, y no hubo violaciones CSP ni errores de consola. No se envió pago. |
| Playwright remoto antes del hash | **Reprodujo parcialmente el fallo y permitió aislarlo**: después de escribir en los tres campos reales, Chrome reportó la violación inline y el hash indicado arriba. No se solicitó token ni se llamó al endpoint de pago. La clave pública se clasificó como no `TEST-` sin imprimirla. |
| HTML estático de Render tras `35eba10` | **Verificado**: HTTP 200 y política `script-src-elem` con el hash específico servido por el frontend. |
| Playwright remoto después del hash | **No verificado**. Una ejecución posterior no encontró el iframe de número. En los intentos siguientes, el backend de Render dejó de responder: `/api/v1/especialidades` agotó 30 s y `/api/v1/health` agotó 90 s (y luego 30 s). No se pudo volver a abrir el flujo real para confirmar el hash en los tres campos. No afirmar como resuelta la verificación real post-hash hasta que el backend vuelva a responder. |
| Regresión Playwright añadida | Crea una cuenta sintética con CSRF, busca un horario de Pediatría disponible, y falla ante cualquier violación CSP, error de consola o `pageerror`; revisa los tres campos visibles y su altura `44–48 px`. Rellena `APRO`, Mastercard de prueba, `11/30` y `123`; nunca genera token, pulsa pagar o envía POST de pago. |

La tarjeta es la publicada en la [documentación oficial de compras de prueba de Mercado Pago Perú](https://www.mercadopago.com.pe/developers/es/docs/checkout-pro-preferences/integration-test/test-purchases). No se usó ni se usará una tarjeta real. La configuración observada en Render no se clasificó como clave de prueba; por eso Playwright solo rellena los campos y comprueba la captura, sin solicitar token ni llamar al backend para crear un pago. Queda pendiente repetir la comprobación en Render cuando `/api/v1/health` vuelva a responder.

### 15.6 Validación de formato de Secure Fields

**Diagnóstico realizado el 6 de diciembre de 2026, antes de cambiar la interfaz:** en Render, con los campos seguros reales, el número Visa de 20 dígitos conservó sus dígitos (el SDK los presentó agrupados), el vencimiento `13/0000` y el CVV `1234` permanecieron en los campos. Con un número reconocido de 16 dígitos y vencimiento/CVV inválidos, el botón de pago llegó a habilitarse. La pantalla solo escuchaba `binChange`, descartaba la configuración de longitud que devuelve `getPaymentMethods` y habilitaba el botón al detectar un método de pago.

Durante esas cargas Chrome también informó un bloqueo `script-src-elem` de un script inline con origen `sdk.mercadopago.com`. La huella no permitida cambió entre cargas (se observaron, entre otras, `voBPR…`, `/mvwut…`, `mMDX…`, `WFSj…` y `nM4X…`); la huella `6Hz…` configurada se mantuvo. Una comparación A/B en Playwright que retiró CSP solo de la respuesta interceptada en el navegador dejó el mismo vencimiento/CVV inválidos y el botón habilitado. Por ello, la CSP no fue la causa de la validación ausente. El formato visual básico seguía funcionando. No se amplió ni relajó CSP; el error de consola de Mercado Pago permanece como incidencia independiente y la regresión continúa detectándolo.

La documentación oficial del [SDK JS de Mercado Pago para Secure Fields](https://github.com/mercadopago/sdk-js/blob/main/docs/fields.md) documenta los eventos `validityChange`/`error`, la actualización de ajustes de `card_number` y `security_code`, y el modo corto de vencimiento. El componente ahora:

- aplica al campo seguro los límites de número y código indicados por la marca detectada;
- solicita vencimiento corto `MM/AA` y consume los eventos de validez/error de los tres campos;
- presenta errores en español enlazados a cada grupo mediante `aria-describedby`/`aria-invalid` y mantiene deshabilitado el pago hasta tener los tres campos válidos;
- conserva el envío de token al backend; la prueba de navegador intercepta ese POST antes de que llegue al backend o al proveedor.

| Verificación | Resultado real |
|---|---|
| `npm run build` | **BUILD correcto**. Permanecen las advertencias existentes de Sass `@import` y de presupuesto inicial (520.53 kB frente a 520 kB). |
| Playwright local, `SIGESMED_E2E_MOCK_MP=1` | **1/1 aprobado**. Los casos Visa de número de 20 dígitos, mes 13, año de 4 dígitos y CVV de 4 dígitos quedaron limitados o marcados inválidos; el caso AmEx del mock acepta 15 dígitos y CVV de 4, y rechaza CVV de 3. El token del arnés llegó al interceptador, no al backend. Esto valida la regresión del componente, no la implementación real del SDK. |
| Playwright con Angular local, API proxied a Render y SDK real | **Validación Visa y AmEx completada**: 20 dígitos Visa, mes inválido, año de cuatro dígitos y CVV Visa de cuatro dígitos quedaron inválidos; AmEx aceptó 15 dígitos/CVV de cuatro y rechazó CVV de tres. `APRO` obtuvo un token no vacío y el POST quedó interceptado antes del backend. Resultado **1 fallido por la aserción CSP**: un `script-src-elem` dinámico (`Mfdt…`) fue bloqueado. La aserción paralela confirmó que ese fue el único error de consola y no hubo `pageerror`. No se envió pago ni se creó cobro. |
| Playwright directo en Render, frontend con commit `d0192ce` | **Validación Visa y AmEx completada** con los mismos casos; `APRO` obtuvo un token no vacío y el POST quedó interceptado antes del backend. Resultado **1 fallido por CSP**: un inline `script-src-elem` con hash dinámico (`+B3/e…`) fue bloqueado. La aserción paralela confirmó que fue el único error de consola y no hubo `pageerror`. No se envió pago ni se creó cobro. |
| `npx ng test --watch=false --browsers=ChromeHeadless` | El bundle de pruebas compiló, pero Karma no pudo iniciar ChromeHeadless en este entorno; no se atribuye resultado de ejecución a las pruebas unitarias. |
| Tarjeta de prueba oficial | Se usó Visa `4009 1753 3280 6176`, vencimiento `11/30`, CVV `123` y titular `APRO`, según [Mercado Pago Perú](https://www.mercadopago.com.pe/developers/es/docs/checkout-api-orders/resources/test-cards). El token se verificó solo como no vacío antes de interceptar el POST; no se imprimió ni se guardó. |

**Pendiente:** la exigencia de cero errores CSP no se cumple: tanto local como Render bloquean el inline dinámico del SDK, con un hash distinto en cada carga. La comparación A/B descartó la CSP como causa del defecto de formato, así que la política se dejó intacta conforme al alcance. Hace falta una tarea CSP separada para resolver el inline dinámico con una política estricta. La interfaz corregida ya se verificó en Render; no se hizo un pago real.
