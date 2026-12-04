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
- **Mercado Pago pago completo con tarjeta + webhook firmado:** **`no probado`** (sin `ngrok` ni `SIGESMED_MP_WEBHOOK_SECRET`). Script auxiliar agregado en [scripts/verify-mercadopago-real.ps1](scripts/verify-mercadopago-real.ps1) (validó localmente rechazo `HTTP 401` ante webhook sin firma).

### 11.6 Bugs Nuevos Detectados y Cerrados

1. **`DevDataInitializer.java` (Alta en primer arranque):** En una base de datos vacía, `seedDemoAccountsIfConfigured()` corría antes de sembrar `DEV-CMP-0001..0036`, dejando sin crear la cuenta demo `DOCTOR` (`62948173`). Movido `vincularDoctorDemo()` después de sembrar médicos.
2. **`_portal-shell.scss` (Accesibilidad WCAG 2AA):** `<code>` dentro de `.sg-notice-bar` heredaba `--bs-code-color` con contraste `4.41:1` (< `4.5:1`). Corregido a `#3D2E05` en negrita (> `11:1`).

### 11.7 Verificación Final Tras Última Edición

- **Backend unitario/MVC (`mvn verify -f backend/pom.xml`):** **`311/311` passed (`Failures: 0, Errors: 0, Skipped: 0`)**.
- **Backend integración (`mvn test -f backend/pom.xml -Pintegration` en esquema temporal local `sigesmed_int_test`):** **`2/2` passed**. **Total backend: `313/313`**.
- **Frontend (`ng build --configuration production` & Karma `ng test`):** Build `0` errores (`25.645 s`), Karma **`11/11 SUCCESS` (`0.813 s`)**.
- **Secretos (`git diff fix/sprint4-hardening..HEAD`):** **`0` coincidencias** de tokens/claves/cadenas de conexión remotas.
