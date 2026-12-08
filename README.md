# 🏥 SIGESMED — Sistema de Gestión de Citas Médicas

Sistema web para la gestión integral de citas médicas del **Policlínico Infantil Nuestra Señora del Sagrado Corazón** (Diócesis de Chosica · San Gregorio, Ate), migrado a una arquitectura desacoplada con **Angular 20**, **Spring Boot 4**, **Flyway** y **PostgreSQL 17 (Supabase)**.

---

## 🎯 Alcance Actual

- **4 portales por rol:**
  - **Paciente:** registro con autocompletado RENIEC, inicio de sesión, consulta de disponibilidad por especialidad/médico/servicio complementario, reserva, reprogramación, cancelación, pago con tarjeta mediante Mercado Pago y registro de Yape/Plin pendiente de validación en caja, descarga de ticket PDF + QR, calendario (`.ics` / Google Calendar), recetas médicas PDF + QR, grupo familiar, mapa de sede y asistente virtual (Gemini + FAQ).
  - **Doctor:** agenda del día, ficha de atención clínica (`GET`/`PUT /doctor/consultas/{citaId}`), emisión de recetas médicas estándar con RxNorm NIH (`POST /doctor/recetas` + PDF/QR), horarios con feriados nacionales (Nager.Date), historial de pacientes, marcación de atención (`ATENDIDA` / `NO_ASISTIO`) y perfil médico.
  - **Recepcionista:** búsqueda de citas por paciente/DNI/médico, consulta RENIEC, reprogramación, confirmación de asistencia/pago presencial, seguimiento de transacciones de pago, ticket PDF + QR, cancelación, historial total y perfil.
  - **Administrador:** panel general, gestión de médicos, especialidades, horarios recurrentes/bloqueos con feriados, recepcionistas, farmacia e inventario de medicamentos (RxNorm), transacciones de pago (`/administrador/pagos`), reportes por rango de fechas y exportación Excel (`.xlsx`), consola de integraciones y perfil.
- **Seguridad:** sesiones HTTP con protección contra fijación de sesión, `BCrypt`, protección CSRF (`XSRF-TOKEN` / `X-XSRF-TOKEN`) y bloqueo automático tras 3 intentos fallidos por 15 minutos.

---

## 💻 Tecnologías Utilizadas

| Tecnología | Rol |
|---|---|
| **Angular 20 (`20.3.36`, `TypeScript`, `SCSS`, `Bootstrap 5`)** | Frontend SPA responsive, portales por rol y gráficos SVG animados |
| **Java 21 + Spring Boot 4** | Backend y API REST (`/api/v1`) con cabeceras HTTP seguras y `HSTS` en `prod` |
| **Spring Security + Spring Data JPA** | Autenticación, autorización por roles, CSRF (`SameSite=Lax`, `Secure` en `prod`), rate-limit IP y política de contraseñas |
| **PostgreSQL 17 (Supabase)** | Base de datos relacional principal (demo y entrega) |
| **PostgreSQL local (`5433`)** | Base de respaldo, pruebas de integración (`-Pintegration`) y carga local |
| **Flyway (`V1` a `V8`)** | Versionamiento automático del esquema e índices de rendimiento en `backend/src/main/resources/db/migration` |
| **JUnit 5 + Mockito + Karma/Jasmine + Playwright + axe-core** | Pruebas unitarias, de integración (concurrencia), JaCoCo, carga, resiliencia, WCAG 2A/2AA y E2E multi-rol |

---

## ☁️ Demo gratuita en Render

La configuración y los pasos para desplegar una **demo sintética** en Render están en [docs/DEPLOY_RENDER_DEMO.md](docs/DEPLOY_RENDER_DEMO.md). El plan gratuito es para pruebas y demostraciones; no uses datos clínicos reales.

---

## 📁 Estructura del Repositorio

```text
sistema_migracion/
├── backend/            # API REST Spring Boot 4 + Flyway + pruebas (unitarias e integración)
├── frontend/           # Aplicación Angular 20 (puerto 4200)
├── scripts/            # Scripts auxiliares de pruebas
├── legacy/             # Código monolítico original de referencia (pre-migración)
├── docker-compose.yml  # PostgreSQL 17 local listo para desarrollo
└── .env.example        # Plantilla opcional de variables de entorno (ej. Supabase)
```

---

## 🚀 Requisitos y Ejecución Local

### 1. Requisitos previos
- **Java JDK 21+** (`java -version`)
- **Apache Maven 3.9+** (`mvn -version`)
- **Node.js 20+ y npm** (`node -v`, `npm -v`)
- **No necesitas instalar PostgreSQL ni Docker:** el backend levanta su propia base PostgreSQL 17 embebida al ejecutarse en local (Windows, macOS y Linux x64).

### 2. Base de datos (automática)
No hay que configurar nada: al ejecutar `mvn spring-boot:run` el backend descarga los binarios de PostgreSQL 17 (solo la primera vez), crea la base, aplica Flyway y carga los datos demo (6 especialidades, 36 médicos y sus horarios). Los datos se guardan en `backend/.sigesmed-local-db/` (ignorada por Git); para empezar de cero basta con borrar esa carpeta.

Cuentas demo de la base embebida (solo para uso local):

| Rol | DNI | Contraseña |
|---|---|---|
| Administrador | `74829105` | `admin123` |
| Recepcionista | `48291637` | `recep123` |
| Médico (Dra. Carmen Rosa Salazar) | `62948173` | `doc123` |

Los pacientes se registran desde la pantalla de registro. En Windows puede hacer falta el *Microsoft Visual C++ Redistributable* si PostgreSQL no arranca.

> **Usar otra base (opcional):** si defines `SIGESMED_DB_URL` (y `SIGESMED_DB_USERNAME`/`SIGESMED_DB_PASSWORD`), el backend usa esa base en vez de la embebida: PostgreSQL local, `docker compose up -d` o **Supabase**. Para activar integraciones externas (RENIEC, pagos con tarjeta de Mercado Pago, Gemini), copia `.env.example` a `.env` en la raíz del proyecto y completa tus credenciales (`.env` está en `.gitignore` y nunca se sube a Git).

### 3. Variables de entorno soportadas

| Variable | Uso | Valor por defecto |
|---|---|---|
| `SIGESMED_DB_URL` | URL JDBC de PostgreSQL/Supabase | `jdbc:postgresql://localhost:5432/sigesmed` |
| `SIGESMED_DB_USERNAME` | Usuario de base de datos | `postgres` |
| `SIGESMED_DB_PASSWORD` | Contraseña de base de datos | `postgres` |
| `SIGESMED_SERVER_PORT` | Puerto HTTP del backend Spring Boot | `8081` |
| `SIGESMED_FRONTEND_ORIGIN` | Origen CORS permitido y URL de retorno de pagos | `http://localhost:4200` |
| `SIGESMED_COOKIE_SECURE` | Marca cookies `JSESSIONID` y `XSRF-TOKEN` como `Secure` (habilitado por defecto en perfil `prod`) | `false` |
| `SIGESMED_HSTS_ENABLED` | Habilita `Strict-Transport-Security` (habilitado por defecto en perfil `prod`) | `false` |
| `SIGESMED_RECOVERY_TTL` | Vigencia de enlaces/tokens de recuperación | `PT30M` |
| `SIGESMED_CITA_PLAZO_CANCELACION` | Anticipación mínima para cancelar/reprogramar | `PT2H` |
| `SIGESMED_DEV_ADMIN_PASSWORD` | Clave inicial de cuenta demo `ADMINISTRADOR` (perfil `dev`) | `""` |
| `SIGESMED_DEV_RECEPCIONISTA_PASSWORD` | Clave inicial de cuenta demo `RECEPCIONISTA` (perfil `dev`) | `""` |
| `SIGESMED_RENIEC_PROVIDER` | Proveedor RENIEC (`apisperu` o `endpoint.pe`) | `apisperu` |
| `SIGESMED_RENIEC_TOKEN` | Token API para consulta de DNI | `""` |
| `SIGESMED_MP_ACCESS_TOKEN` | Access Token de Mercado Pago; usa credenciales de prueba en Render | `""` |
| `SIGESMED_MP_PUBLIC_KEY` | Public Key de la misma aplicación; habilita los campos seguros de tarjeta | `""` |
| `SIGESMED_MP_WEBHOOK_SECRET` | Secreto HMAC-SHA256 para validar webhooks de MP (rechaza eventos con `ts` fuera de ±300 s) | `""` |
| `SIGESMED_MP_PERMITIR_WEBHOOK_SIN_FIRMA` | **Solo desarrollo local:** acepta webhooks sin firma si no hay secreto | `false` |
| `SIGESMED_MP_NOTIFICATION_URL` | URL pública del webhook de Mercado Pago | `""` |
| `SIGESMED_TARIFA_CONSULTA` | Tarifa que calcula el servidor para una cita médica | `40.00` |
| `SIGESMED_TARIFA_SERVICIO_COMPLEMENTARIO` | Tarifa que calcula el servidor para un servicio complementario | `35.00` |
| `SIGESMED_GEMINI_API_KEY` | Clave de Google Gemini / Vertex AI para el asistente | `""` |
| `SIGESMED_TEST_DB_URL` | Base de datos aislada para `-Pintegration` | *(requerido en `-Pintegration`)* |

### 4. Levantar Backend (puerto `8081`)
```powershell
cd backend
mvn spring-boot:run
```
La primera vez tarda un poco más (descarga de PostgreSQL embebido). Flyway ejecutará automáticamente las migraciones (`V1` a `V8`) al iniciar. Para producción usar `--spring.profiles.active=prod` (habilita `HSTS` y cookies `Secure`).

### 5. Levantar Frontend (puerto `4200`)
```powershell
cd frontend
npm install
npm start
```
Luego abre `http://localhost:4200` en tu navegador.

---

## 🧪 Pruebas

- **Backend (unitarias y seguridad, sin tocar BD de integración):**
  ```powershell
  mvn test -f backend/pom.xml
  ```
- **Backend (concurrencia e integración contra `SIGESMED_TEST_DB_URL`):**
  ```powershell
  # SIGESMED_TEST_DB_URL debe apuntar a un esquema temporal vacío en la instancia local 127.0.0.1:5433.
  # Define la URL solo en esta sesión; define SIGESMED_TEST_DB_USERNAME/PASSWORD en el entorno local.
  $env:SIGESMED_TEST_DB_URL = "jdbc:postgresql://127.0.0.1:5433/sigesmed_test?currentSchema=<esquema_temporal>"
  mvn test -Pintegration -f backend/pom.xml
  Remove-Item Env:SIGESMED_TEST_DB_URL
  ```
  Elimina el esquema temporal después de la ejecución. No guardes estas variables ni credenciales en `.env` o Git.
- **Frontend (build producción y unitarias Karma):**
  ```powershell
  npm --prefix frontend run build -- --configuration production
  npm --prefix frontend test -- --watch=false --browsers=ChromeHeadless
  ```
- **Frontend (E2E multi-rol Playwright en Chrome escritorio, móvil 375px y Firefox):**
  ```powershell
  npx --prefix frontend playwright test --config=frontend/playwright.config.ts
  ```
- **Nota JaCoCo y resumen Sprint 4:** el reporte JaCoCo excluye únicamente `DevDataInitializer` (siembra exclusiva de desarrollo); últimas métricas verificadas en `fix/sprint4-total`: **323 pruebas backend (`88,99 %` ramas / `94,56 %` líneas)**, **31 pruebas frontend (`70,85 %` líneas)** y **Playwright `10 passed / 2 skipped` (`0` fallos)**.
- **Webhook local de Mercado Pago:** ejecuta [scripts/verify-webhook-local.ps1](scripts/verify-webhook-local.ps1) con el backend y un esquema de prueba aislado; la guía y los límites del pago con tarjeta están en [docs/VERIFICACION_SPRINT4.md](docs/VERIFICACION_SPRINT4.md).
- **Webhook firmado local:** con el backend apuntando a un esquema QA aislado y el secreto de webhook definido solo en esa ejecución, ejecuta:
  ```powershell
  .\scripts\verify-webhook-local.ps1 -Mode all-with-secret -PgSchema sigesmed_qa_prueba -PgDatabase sigesmed_test -PgPort 5433 -CitaId 1
  ```
  Tras reiniciar el backend sin `SIGESMED_MP_WEBHOOK_SECRET`, ejecuta `-Mode no-secret` con los mismos parámetros. El script solo envía avisos y consulta el estado; no inicia el backend ni prepara datos. Las credenciales PostgreSQL se leen de `SIGESMED_TEST_DB_USERNAME` / `SIGESMED_TEST_DB_PASSWORD` (o `PGUSER` / `PGPASSWORD`) y no se muestran.
- **Auditoría QA, seguridad, cobertura y carga Sprint 4:** Ver resultados reales en [docs/VERIFICACION_SPRINT4.md](docs/VERIFICACION_SPRINT4.md).
