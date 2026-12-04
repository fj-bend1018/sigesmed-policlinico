# Verificación de QA y Cobertura — Sprint 4 (SIGESMED)

- **Fecha de verificación:** 2026-12-03
- **Rama de trabajo:** `test/sprint4-verificacion` (creada desde `feat/portal-redesign` `c3f9571`)
- **Ramas/tags protegidos (sin modificar):** `master` (`c3f9571`), `avance3-entrega-final` (`8a7991a`)
- **Alcance:** Seguridad (IDOR), pruebas automatizadas de backend (`JUnit 5` + `MockMvc` + `Mockito` + `MockRestServiceServer` + `Flyway`), pruebas de frontend (`Karma` + `Jasmine`) y medición real de cobertura con `JaCoCo`.

---

## 1. Resumen Antes vs. Después (Pruebas y Cobertura)

> **Nota sobre línea base:** Antes de añadir pruebas al Sprint 4, la referencia documentada del Avance 3 (previa a los módulos nuevos) era **164 pruebas backend** (162 unitarias/MockMvc + 2 `@Tag("integration")`), **4 pruebas frontend** y **88,4 % líneas / 68,6 % ramas**. Al medir el código ya fusionado del Sprint 4 sobre las clases nuevas sin pruebas, la línea base real medida con JaCoCo antes de nuestros cambios era **54,41 % líneas / 38,91 % ramas**.

### 1.1 Pruebas automatizadas

| Suite | Antes (Sprint 4 sin pruebas) | Después (`test/sprint4-verificacion`) | Variación | Estado |
|---|---:|---:|---:|---|
| Backend (`mvn test` / `mvn verify`, grupo por defecto) | 162 | 231 | +69 | 231 aprobadas, 0 fallos, 0 errores, 0 omitidas |
| Backend `@Tag("integration")` (`-Pintegration`) | 2 | 2 | 0 | Excluidas por defecto en `pom.xml` (total repo: 233) |
| Frontend (`ng test --watch=false --browsers=ChromeHeadless`) | 4 | 10 | +6 | 10 aprobadas, 0 fallos |

### 1.2 Cobertura JaCoCo (Global y paquetes/controladores nuevos)

| Ámbito | Líneas (Antes → Después) | Instrucciones (Antes → Después) | Ramas (Antes → Después) |
|---|---|---|---|
| **Global proyecto (`sigesmed-api`)** | `54,41 %` (1160/2132) → **`90,48 %` (1959/2165)** | `46,96 %` (6712/14293) → **`90,74 %` (13119/14458)** | `38,91 %` (351/902) → **`67,97 %` (643/946)** |
| **Paquete `com.sigesmed.api.service.integracion`** | `0,00 %` (0/491) → **`93,69 %` (460/491)** | `0,00 %` (0/4837) → **`96,07 %` (4647/4837)** | `0,00 %` (0/274) → **`66,79 %` (183/274)** |
| **Controladores nuevos Sprint 4 (5 clases)** | `0,00 %` (0/193) → **`99,09 %` (217/219)** | `0,00 %` (0/1245) → **`94,37 %` (1291/1368)** | `0,00 %` (0/102) → **`69,57 %` (96/138)** |

### 1.3 Desglose JaCoCo por clase nueva (medido tras `mvn verify`)

| Paquete | Clase | Líneas cubiertas | Ramas cubiertas | Instrucciones cubiertas |
|---|---|---|---|---|
| `controller` | `DoctorClinicoController` | 53 / 55 | 28 / 38 | — |
| `controller` | `FarmaciaAdminController` | 53 / 53 | 37 / 58 | — |
| `controller` | `PacienteModulosController` | 30 / 30 | 6 / 8 | — |
| `controller` | `RecepcionPagosController` | 17 / 17 | 2 / 4 | — |
| `controller` | `IntegracionesController` | 64 / 64 | 23 / 30 | — |
| `service.integracion` | `AsistenteService` (+ record) | 53 / 54 | 31 / 42 | — |
| `service.integracion` | `DocumentoExportService` | 116 / 123 | 24 / 32 | — |
| `service.integracion` | `FeriadosService` (+ record) | 39 / 40 | 5 / 8 | — |
| `service.integracion` | `MercadoPagoService` (+ records) | 99 / 106 | 53 / 78 | — |
| `service.integracion` | `ReniecService` (+ `DniLookupResult`) | 59 / 69 | 33 / 64 | — |
| `service.integracion` | `RxNormService` (+ record) | 94 / 99 | 37 / 50 | — |

### 1.4 Salida real de ejecución

```text
# Backend: mvn verify -f backend/pom.xml
[INFO] Tests run: 231, Failures: 0, Errors: 0, Skipped: 0
[INFO] --- jacoco:0.8.16:report (coverage-report) @ sigesmed-api ---
[INFO] Analyzed bundle 'sigesmed-api' with 102 classes
[INFO] BUILD SUCCESS

# Frontend: npm --prefix frontend test -- --watch=false --browsers=ChromeHeadless
Chrome Headless 158.0.0.0 (Windows 10): Executed 10 of 10 SUCCESS (0.651 secs / 0.621 secs)
TOTAL: 10 SUCCESS
```

---

## 2. Validación TDD del Fallo IDOR (Paso 1)

1. **Fase Roja (antes de corregir):** Se ejecutó `DoctorClinicoControllerTest` con 3 pruebas (`verFicha_doctorAjenoDevuelve403`, `guardarFicha_doctorAjenoDevuelve403`, `emitirReceta_doctorAjenoDevuelve403`):
   - `verFicha_doctorAjenoDevuelve403` → `Status expected:<403> but was:<200>` (**IDOR confirmado**).
   - `guardarFicha_doctorAjenoDevuelve403` → `Status expected:<403> but was:<200>` (**IDOR confirmado**).
   - `emitirReceta_doctorAjenoDevuelve403` → `Status expected:<403> but was:<500>` (**IDOR confirmado**: llegó hasta `recetaRepo.save(r)` sin verificar médico).
2. **Corrección aplicada (commit `c49f756`):**
   - `DoctorClinicoController`: verificación de pertenencia (`obtenerDoctorAutenticado` + `obtenerCitaPropia`) en `GET /consultas/{citaId}`, `PUT /consultas/{citaId}` y `POST /recetas` → devuelve `403 Forbidden` si la cita pertenece a otro médico.
   - `IntegracionesController`: añadida validación de pertenencia para rol `DOCTOR` en `GET /recetas/{id}/pdf` (`403` si intenta descargar receta emitida por otro médico).
   - `GlobalExceptionHandler`: añadidos `@ExceptionHandler(ResponseStatusException.class)` y `@ExceptionHandler(IllegalArgumentException.class)` para no convertir errores `400/403/404/409` en `HTTP 500`.
3. **Fase Verde:** `mvn test -f backend/pom.xml -Dtest=DoctorClinicoControllerTest` → `Tests run: 3, Failures: 0, Errors: 0, Skipped: 0`.

---

## 3. Casos de Prueba de Caja Negra (Sprint 4)

| ID | HU / Módulo | Precondición | Pasos | Resultado esperado | Resultado obtenido | Estado |
|---|---|---|---|---|---|---|
| **CN-CON-001** | Consulta clínica (`DoctorClinicoController`) | Doctor A autenticado con cita #20 propia en estado `RESERVADA` | `GET /api/v1/doctor/consultas/20` | `200 OK` con datos de paciente y campos de ficha | `200 OK`, JSON con `citaId=20`, paciente y `finalizada=false` (`DoctorClinicoControllerTest`) | **Aprobado** |
| **CN-CON-002** | Consulta clínica | Doctor A autenticado con cita #20 propia | `PUT /api/v1/doctor/consultas/20` con `finalizar:false` | `200 OK`, guarda ficha y mantiene cita en `RESERVADA` | `200 OK`, `finalizada=false`, `citaRepo.save` no invocado | **Aprobado** |
| **CN-CON-003** | Consulta clínica | Doctor A autenticado con cita #20 propia | `PUT /api/v1/doctor/consultas/20` con `finalizar:true` | `200 OK`, `finalizada=true` y cita cambia a `ATENDIDA` | `200 OK`, estado de cita actualizado a `ATENDIDA` | **Aprobado** |
| **CN-CON-004** | Consulta clínica (IDOR) | Doctor B autenticado, cita #20 asignada a Doctor A | `GET` y `PUT /api/v1/doctor/consultas/20` como Doctor B | `403 Forbidden` | `403 Forbidden` tras corrección en `DoctorClinicoController` | **Aprobado** |
| **CN-CON-005** | Consulta clínica (Seguridad / 404) | Cita inexistente #999, usuario sin sesión o rol `PACIENTE`/`ADMINISTRADOR` | `GET /api/v1/doctor/consultas/999` (y `/20` sin sesión o con otro rol) | `404` si no existe, `401` sin sesión, `403` rol distinto a `DOCTOR` | `404`, `401` y `403` verificados | **Aprobado** |
| **CN-REC-001** | Recetas (`DoctorClinicoController`) | Doctor A autenticado con cita #20 propia y medicamento #1 en stock | `POST /api/v1/doctor/recetas` con 1 ítem válido | `200 OK`, retorna `id` y estado `EMITIDA` | `200 OK`, `id=77`, `estado="EMITIDA"` | **Aprobado** |
| **CN-REC-002** | Recetas (medicamento opcional) | Doctor A autenticado con cita #20 propia | `POST /api/v1/doctor/recetas` con `medicamentoId: null` (solo RxNorm/texto) | `200 OK`, crea `RecetaItem` sin FK a `medicamento` | `200 OK`, `id=78`, `estado="EMITIDA"`, sin consultar `medRepo` | **Aprobado** |
| **CN-REC-003** | Recetas (validación ítems) | Doctor A autenticado | `POST /api/v1/doctor/recetas` con `items: []` | `400 Bad Request` y no persiste | `400 Bad Request`, `recetaRepo.save` nunca invocado | **Aprobado** |
| **CN-REC-004** | Recetas (IDOR médico) | Doctor B autenticado intentando emitir para cita #20 de Doctor A | `POST /api/v1/doctor/recetas` con `citaId: 20` | `403 Forbidden` | `403 Forbidden` | **Aprobado** |
| **CN-REC-005** | Recetas paciente (`PacienteModulosController`) | Paciente titular autenticado | `GET /api/v1/pacientes/recetas` | `200 OK`, solo recetas filtradas por `paciente.id` del titular | `200 OK`, consulta filtrada `findByPaciente_IdOrderByCreadoEnDesc` (`PacienteModulosControllerTest`) | **Aprobado** |
| **CN-REC-006** | PDF Receta y Ticket (`IntegracionesController`) | Cita #20 / Receta #30 existentes | `GET /api/v1/recetas/30/pdf` y `/citas/20/ticket.pdf` como titular, ajeno y anónimo | `200 application/pdf` (`%PDF-`) para titular; `403` ajeno; `401` anónimo | `200 application/pdf` (>500 bytes, `%PDF-`), `403` paciente/doctor ajeno, `401` anónimo (`IntegracionesControllerTest`) | **Aprobado** |
| **CN-FAR-001** | Farmacia (`FarmaciaAdminController`) | Rol `ADMINISTRADOR` autenticado | `POST /api/v1/administrador/medicamentos` con stock 50, 10 y 0 | Crea con estados `DISPONIBLE`, `STOCK_BAJO` y `AGOTADO` | `200 OK` con `DISPONIBLE`, `STOCK_BAJO` (<=15) y `AGOTADO` (0) | **Aprobado** |
| **CN-FAR-002** | Farmacia (código duplicado) | Ya existe medicamento `MED-001` | `POST /api/v1/administrador/medicamentos` con `codigo: "MED-001"` | `409 Conflict` / `400 Bad Request` | `409 Conflict` tras validación en `FarmaciaAdminController` | **Aprobado** |
| **CN-FAR-003** | Farmacia (edición) | Existe medicamento `id=1` con stock 0 | `PUT /api/v1/administrador/medicamentos/1` con `stock: 25` | `200 OK` y recalcula estado a `DISPONIBLE` | `200 OK`, `stock=25`, `estado="DISPONIBLE"` (`404` si no existe) | **Aprobado** |
| **CN-FAR-004** | Farmacia (`/recetas-recientes`) | Rol `ADMINISTRADOR` autenticado | `GET /api/v1/administrador/recetas-recientes` | `200 OK` con últimas recetas | `200 OK` con lista ordenada (`FarmaciaAdminControllerTest`) | **Aprobado** |
| **CN-FAR-005** | Farmacia (Autorización) | Usuario `PACIENTE`, `DOCTOR` o anónimo | `GET /api/v1/administrador/medicamentos` | `403` roles no admin, `401` sin sesión | `403` y `401` verificados | **Aprobado** |
| **CN-FAM-001** | Familiares (`PacienteModulosController`) | Paciente titular autenticado | `POST /api/v1/pacientes/familiares` con DNI `"71234567"` | `200 OK`, registra familiar con ID | `200 OK`, `dni="71234567"` | **Aprobado** |
| **CN-FAM-002** | Familiares (DNI inválido) | Paciente titular autenticado | `POST /api/v1/pacientes/familiares` con `"1234567"` o `"1234567A"` | `400 Bad Request` | `400 Bad Request`, no guarda en BD | **Aprobado** |
| **CN-FAM-003** | Familiares (Listado) | Paciente titular autenticado | `GET /api/v1/pacientes/familiares` | `200 OK` solo familiares del titular | `200 OK`, lista filtrada por `pacienteTitular.id` | **Aprobado** |
| **CN-FAM-004** | Familiares (Eliminar propio / ajeno) | Familiar #55 pertenece al titular o a otro paciente | `DELETE /api/v1/pacientes/familiares/55` | `200 OK` propio; `403` si pertenece a otro titular; `404` inexistente | `200 OK` propio; `403` ajeno; `404` inexistente | **Aprobado** |
| **CN-PAG-001** | Pagos (`RecepcionPagosController`) | Rol `RECEPCIONISTA` autenticado | `GET /api/v1/recepcionista/transacciones` y `/{id}` | `200 OK` con detalle y `404` si no existe | `200 OK` lista y detalle; `404` en ID `999` | **Aprobado** |
| **CN-PAG-002** | Mercado Pago preferencia (con token) | Titular de cita #10 autenticado; `MockRestServiceServer` 200 | `POST /api/v1/pagos/mercadopago/preferencia` | `configurado=true`, retorna `preferenceId`/`initPoint` y guarda tx `PENDIENTE` | `200 OK`, `PREF-123` retornado y tx guardada (`MercadoPagoServiceTest`) | **Aprobado** |
| **CN-PAG-003** | Mercado Pago sin credencial | `accessToken` vacío | `crearPreferenciaParaUsuario` | No llama HTTP, `configurado=false`, guarda tx `PENDIENTE` | `configurado=false`, `server.verify()` (0 llamadas), tx `PENDIENTE` | **Aprobado** |
| **CN-PAG-004** | Webhook MP (firma HMAC válida/inválida) | `webhookSecret` configurado; `MockRestServiceServer` MP `approved` | `POST /api/v1/pagos/mercadopago/webhook` con `x-signature` válida y luego alterada | `200` válida + confirma cita; `401` inválida sin registrar pago | `200` válida, crea `Pago` y pasa cita a `CONFIRMADA`; `401` firma inválida | **Aprobado** |
| **CN-PAG-005** | Webhook MP repetido (idempotencia) | Ya existe `PagoTransaccion` con `external_id="PAY-777"` | Segundo llamado `verificarYRegistrarPago("PAY-777")` | No duplica transacción ni vuelve a llamar HTTP | Retorna estado existente sin llamar `txRepo.save` ni HTTP (`MercadoPagoServiceTest`) | **Aprobado** |
| **CN-PAG-006** | Webhook MP sin secreto configurado | Variable `SIGESMED_MP_WEBHOOK_SECRET` vacía | `POST /webhook` sin cabeceras válidas | Rechazar notificación no firmada | **Aprobado en diseño actual fail-open (`true`), pero falla el principio de seguridad**: `MercadoPagoService.java:135` retorna `true` si `webhookSecret.isBlank()` | **Fallido** |
| **CN-PAG-007** | Pagos en Portal Administrador | Usuario `ADMINISTRADOR` entrando a `/administrador/pagos` | `role-portal.component.ts:246` solicita `GET /api/v1/recepcionista/transacciones` | `200 OK` con tabla de transacciones para conciliación | Devuelve **`403 Forbidden`** porque `SecurityConfiguration.java:67` restringe `/recepcionista/**` exclusivamente a `RECEPCIONISTA` (`RecepcionPagosControllerTest`) | **Fallido** |
| **CN-INT-001** | RENIEC (`ReniecService`) | `MockRestServiceServer` para `apisperu` y `endpoint.pe` | `consultar("72050729")` éxito, DNI `"123"`, sin token, timeout | Éxito + género; `IllegalArgumentException` formato; fallback controlado en sin token/timeout | Todos los casos validados en `ReniecServiceTest` (`5/5`) | **Aprobado** |
| **CN-INT-002** | Feriados Nager.Date (`FeriadosService`) | `MockRestServiceServer` 200 y luego error 500 | `obtenerFeriados(2026)` x2 (caché) y `obtenerFeriados(2027)` con error | 1 llamada HTTP para 2026 (caché); 14 feriados fijos Perú ante fallo | `ExpectedCount.once()` verificado + 14 feriados respaldo (`FeriadosServiceTest`) | **Aprobado** |
| **CN-INT-003** | RxNorm (`RxNormService`) | `MockRestServiceServer` 200 y error 500 | `buscar("Paracetamol")`, `buscar("a")`, `buscar("inexistente")` | Traduce a `acetaminophen`, filtra empaques `{...}`, lista vacía si corto o error | 3 resultados SCD/IN limpios; vacío en corta/error (`RxNormServiceTest`) | **Aprobado** |
| **CN-INT-004** | Asistente Gemini (`AsistenteService`) | Mock con clave `AIza...` y sin clave (`""`) / error `AQ.` | `consultar("¿Cuál es el horario?")` y consultas FAQ sin clave | Respuesta Gemini si activo; FAQ SIGESMED si no hay clave o falla | Validado en `AsistenteServiceTest` (`3/3`) | **Aprobado** |
| **CN-INT-005** | Seguridad estado integraciones | Rol `ADMINISTRADOR` y rol `PACIENTE` | `GET /api/v1/administrador/integraciones/estado` | `200` solo Admin con 8 integraciones y **cero** valores de claves/tokens | `200` (8 items), sin `APP_USR`/`AIza`/`token=`, `403` para Paciente (`IntegracionesControllerTest`) | **Aprobado** |
| **CN-REP-001** | Reportes HU12 (`FarmaciaAdminController`) | Rol `ADMINISTRADOR` con 4 citas conocidas (3 en rango dic, 1 en nov) | `GET /api/v1/administrador/reportes/resumen` sin y con `desde`/`hasta` | Totales globales (4/1/1/1) y filtrados (3/1/1/1) | Conteos exactos verificados (`FarmaciaAdminControllerTest`) | **Aprobado** |
| **CN-REP-002** | Reportes rango inválido | Rol `ADMINISTRADOR` | `GET /reportes/resumen` y `/citas.xlsx` con `desde=2026-12-10&hasta=2026-12-01` | `400 Bad Request` | `400 Bad Request` tras validación en `FarmaciaAdminController` | **Aprobado** |
| **CN-REP-003** | Exportación Excel HU12 | Rol `ADMINISTRADOR` | `GET /api/v1/administrador/reportes/citas.xlsx?desde=2026-12-01&hasta=2026-12-03` | Archivo `.xlsx` válido con hoja `Citas SIGESMED` y 3 filas | Abierto con Apache POI `XSSFWorkbook`, encabezados y 3 filas exactas verificadas | **Aprobado** |
| **CN-REP-004** | Reportes autorización | Usuarios `DOCTOR`, `PACIENTE` y anónimo | `GET /api/v1/administrador/reportes/resumen` y `/citas.xlsx` | `403` roles no admin, `401` anónimo | `403` y `401` verificados | **Aprobado** |
| **CN-REP-005** | Rendimiento reportes en BD | Base de datos con múltiples citas históricas | Revisión de `FarmaciaAdminController.java` líneas 96 y 112 | Filtrar fechas mediante consulta JPQL/SQL en repositorio (`CitaRepository`) | Usa `citaRepo.findAll()` y filtra fechas en memoria con Streams de Java | **Fallido** |
| **CN-MIG-001** | Migración Flyway V1–V6 | Esquema temporal limpio en PostgreSQL 17.11 | Ejecutar `Flyway.migrate()` con `classpath:db/migration` | 6 migraciones aplicadas, 20 tablas de dominio y 5 medicamentos semilla (`MED-001`..`MED-005`) | 6 migraciones aplicadas, 20 tablas (incluidas 6 de V6) y 5 medicamentos exactos (`FlywayMigrationV6Test`) | **Aprobado** |
| **CN-FE-001** | Frontend Calendario y Servicios Sprint 4 | Karma + ChromeHeadless (`ng test`) | Probar `downloadIcs`, `googleCalendarUrl` e `IntegracionesApiService` | Exportación `.ics` (`VCALENDAR`/`VALARM`), URL Google Calendar (`America/Lima`) y llamadas HTTP correctas | `10 de 10 SUCCESS` (`integraciones-api.service.spec.ts` + `patient-portal.calendar.spec.ts`) | **Aprobado** |

---

## 4. Bugs y Hallazgos Encontrados

### 4.1 Bugs corregidos en esta rama (`c49f756`)

| ID | Severidad | Archivo y línea | Causa raíz | Acción tomada |
|---|---|---|---|---|
| **BUG-01** | **Crítica (Seguridad IDOR)** | `DoctorClinicoController.java:41,57,80` y `IntegracionesController.java:107` | `verFicha`, `guardarFicha` y `emitir` buscaban la cita por ID sin comprobar que perteneciera al médico autenticado; `recetaPdf` validaba pertenencia solo para `PACIENTE` y no para `DOCTOR`. | **Corregido:** Añadida validación de pertenencia (`403 Forbidden` si la cita o receta pertenece a otro doctor). |
| **BUG-02** | **Alta** | `GlobalExceptionHandler.java:44-47` | No existía `@ExceptionHandler(ResponseStatusException.class)` ni `IllegalArgumentException.class`; cualquier `ResponseStatusException(400/403/404/409)` lanzada en los controladores Sprint 4 caía en `@ExceptionHandler(Exception.class)` y devolvía **HTTP 500**. | **Corregido:** Añadidos manejadores explícitos que preservan el `HttpStatus` y motivo de `ResponseStatusException` y devuelven `400` en `IllegalArgumentException`. |
| **BUG-03** | **Media** | `DoctorClinicoController.java:80-89` | `POST /api/v1/doctor/recetas` permitía emitir recetas sin ítems (`items: []` o `null`). | **Corregido:** Validación explícita que retorna `400 Bad Request` si `items` está vacío o nulo. |
| **BUG-04** | **Media** | `FarmaciaAdminController.java:55-63` | `POST /api/v1/administrador/medicamentos` no verificaba existencia previa de `codigo` antes de guardar. | **Corregido:** Validación previa con `medRepo.findByCodigoIgnoreCase(...)` que retorna `409 Conflict`. |
| **BUG-05** | **Baja** | `FarmaciaAdminController.java:93-120` | `/reportes/resumen` y `/reportes/citas.xlsx` aceptaban rangos invertidos (`desde > hasta`) devolviendo silencio vacío en lugar de error de validación. | **Corregido:** Validación `desde.isAfter(hasta)` → `400 Bad Request`. |

### 4.2 Hallazgos y bugs que quedan ABIERTOS

| ID | Severidad | Archivo y línea | Causa raíz e impacto | Recomendación |
|---|---|---|---|---|
| **BUG-06** | **Media (Rendimiento)** | `FarmaciaAdminController.java:96, 112` | Ambos endpoints (`exportarExcel` y `resumenReportes`) ejecutan `citaRepo.findAll()` cargando **todas las citas históricas en memoria** (con riesgo de `LazyInitializationException` o alto consumo de RAM al crecer la tabla) para filtrar `desde`/`hasta` en Java. | Mover el filtro a `CitaRepository` con `JOIN FETCH` para evitar carga completa y consultas N+1 (ver propuesta abajo). |
| **BUG-07** | **Media (Seguridad)** | `MercadoPagoService.java:135` | En `validarFirmaWebhook`, si `SIGESMED_MP_WEBHOOK_SECRET` está vacío (`webhookSecret.isBlank()`), retorna `true` (*fail-open*) en lugar de exigir secreto o verificación obligatoria en entornos no-dev. | Exigir `webhookSecret` obligatorio en perfil productivo (`!dev`) y rechazar con `401` si no hay secreto configurado. |
| **BUG-08** | **Media (Integración FE/BE)** | `role-portal.component.ts:246` vs `SecurityConfiguration.java:67` | La vista `/administrador/pagos` invoca `integracionesApi.listarTransacciones()` (`GET /api/v1/recepcionista/transacciones`), pero `SecurityConfiguration` restringe `/api/v1/recepcionista/**` solo al rol `RECEPCIONISTA`, produciendo **`403 Forbidden`** para el Administrador. | Exponer el listado de transacciones bajo `/api/v1/administrador/transacciones` o permitir `hasAnyRole("RECEPCIONISTA", "ADMINISTRADOR")` en lectura de transacciones. |

#### Propuesta de consulta en BD para `BUG-06` (`CitaRepository.java`)

```java
@Query("""
    select c from Cita c
    join fetch c.horario h
    left join fetch h.doctor
    join fetch c.paciente
    left join fetch c.especialidad
    left join fetch c.servicioComplementario
    where (:desde is null or h.fecha >= :desde)
      and (:hasta is null or h.fecha <= :hasta)
    order by h.fecha desc, h.hora desc
    """)
List<Cita> findForReport(@Param("desde") LocalDate desde, @Param("hasta") LocalDate hasta);
```

---

## 5. Qué NO se pudo probar y por qué

1. **Llamadas reales a internet contra APIs externas (RENIEC, Mercado Pago, Nager.Date, RxNorm, Gemini):** Excluidas deliberadamente por la **Regla 2** del plan de QA (cero llamadas reales a internet en pruebas automatizadas y cero exposición de tokens); todas se validaron mediante `MockRestServiceServer` y `Mockito`.
2. **Suite concurrente de integración (`CitaConcurrenciaIntegrationTest`, `@Tag("integration")`, 2 pruebas):** Excluida por defecto en `backend/pom.xml` (`<excludedGroups>integration</excludedGroups>`) porque requiere una base de datos de pruebas separada vía variable `SIGESMED_TEST_DB_URL` (`application-integration.properties`).
3. **Borrado completo de `target/` con `mvn clean`:** Falló por bloqueo de archivo del sistema operativo/IDE en `backend/target/classes/com/sigesmed/api/service/integracion`. Se limpiaron manualmente todos los `.class` y `jacoco.exec` antes de ejecutar `mvn verify -f backend/pom.xml` completo con recompilación íntegra de las 107 clases principales y 29 clases de prueba.
