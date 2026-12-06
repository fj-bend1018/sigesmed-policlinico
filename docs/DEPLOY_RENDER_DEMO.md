# Despliegue de demo SIGESMED en Render

## Alcance y protección de datos

Esta rama prepara una demo pública con cuentas, médicos, horarios y catálogos sintéticos. No registra pacientes ni citas al iniciar. No uses información real de pacientes, documentos, pagos ni atenciones clínicas en esta demo.

El plan gratuito de Render es para pruebas y demostraciones, no para aplicaciones clínicas en producción. Sus web services se suspenden tras 15 minutos sin tráfico, tardan alrededor de un minuto en volver a iniciar, pueden reiniciarse y tienen sistema de archivos efímero. Por ello la aplicación usa una base PostgreSQL externa y un esquema dedicado. Consulta [las limitaciones del plan gratuito de Render](https://render.com/docs/free).

La demo está publicada en Render: frontend `https://sigesmed-policlinico-web.onrender.com` y backend `https://sigesmed-policlinico.onrender.com`. Este documento conserva los pasos de configuración/recreación; las variables sensibles se administran directamente en Render y no se leen ni se modifican desde el repositorio.

## Rama y archivos de esta preparación

- Rama de despliegue: `deploy/render`.
- Backend: `backend/Dockerfile`, ejecutado como usuario sin privilegios y con límites de memoria apropiados para el plan gratuito.
- Frontend: configuración Angular de producción con API relativa a `/api/v1`.
- Perfil de demo: `render-demo`, junto con `prod`; genera cuentas operativas sintéticas y catálogo de muestra, sin datos de pacientes ni citas.
- Migraciones: Flyway trabaja en el esquema indicado por `SIGESMED_DB_SCHEMA`.

## 1. Crear el web service del backend

En Render, crea **New → Web Service** y conecta el repositorio público de SIGESMED, rama `deploy/render`.

Configura:

| Ajuste | Valor |
|---|---|
| Runtime / Language | Docker |
| Root Directory | `backend` |
| Dockerfile Path | `Dockerfile` |
| Docker Context | `.` |
| Instance Type | Free |
| Health Check Path | `/api/v1/health` |

El Dockerfile toma el puerto que Render entrega en `PORT`; no agregues un puerto fijo en Render.

### Variables del backend

Agrégalas en **Environment** del web service. No guardes sus valores en archivos del repositorio.

| Variable | Configuración |
|---|---|
| `SPRING_PROFILES_ACTIVE` | `prod,render-demo` |
| `SIGESMED_DB_URL` | URL JDBC del pooler de sesión Supabase, con puerto `5432`, `sslmode=require` y `currentSchema=sigesmed_render_demo` (ver formato abajo). |
| `SIGESMED_DB_USERNAME` | Usuario exacto que entrega Supabase para Session pooler; suele tener formato `postgres.<project-ref>`. |
| `SIGESMED_DB_PASSWORD` | Contraseña de la base, agregada solo en Render. |
| `SIGESMED_DB_SCHEMA` | `sigesmed_render_demo` |
| `SIGESMED_RENDER_ADMIN_PASSWORD` | Contraseña nueva para la cuenta demo de administración; mínimo 16 caracteres. |
| `SIGESMED_RENDER_RECEPCIONISTA_PASSWORD` | Contraseña nueva para la cuenta demo de recepción; mínimo 16 caracteres. |
| `SIGESMED_RENDER_DOCTOR_PASSWORD` | Contraseña nueva para la cuenta demo de doctor; mínimo 16 caracteres. |
| `SIGESMED_FRONTEND_ORIGIN` | URL HTTPS exacta del Static Site, sin barra final. |
| `SIGESMED_MP_ACCESS_TOKEN` | Access Token de Mercado Pago. Para validaciones en Render, usa las credenciales de prueba del proveedor. |
| `SIGESMED_MP_PUBLIC_KEY` | Public Key de la misma aplicación de Mercado Pago; habilita los campos seguros de tarjeta. |
| `SIGESMED_MP_WEBHOOK_SECRET` | Clave de firma configurada en Mercado Pago para ese webhook. No uses aquí el secreto local de pruebas: no es la clave de Mercado Pago. |
| `SIGESMED_MP_PERMITIR_WEBHOOK_SIN_FIRMA` | `false` (también es el valor forzado por `prod`). |
| `SIGESMED_MP_NOTIFICATION_URL` | `https://<backend>.onrender.com/api/v1/pagos/mercadopago/webhook` |
| `SIGESMED_RENIEC_TOKEN` | Opcional; token del proveedor RENIEC si se habilita la consulta real. |
| `SIGESMED_GEMINI_API_KEY` | Opcional; clave para el asistente Gemini. |

En **Supabase → Connect → Session pooler**, copia el host, puerto y usuario que muestra el Dashboard. Usa este formato, reemplazando los marcadores localmente:

```text
jdbc:postgresql://<POOLER-HOST>:5432/postgres?sslmode=require&currentSchema=sigesmed_render_demo
```

El pooler de sesión es una opción IPv4 para clientes persistentes; el pooler transaccional usa otro puerto y tiene restricciones para sentencias preparadas. No uses `public`: el esquema `sigesmed_render_demo` mantiene las migraciones de esta demo separadas del resto de la base. La aplicación crea el esquema si el usuario de base tiene permiso. Consulta [las opciones de conexión de Supabase](https://supabase.com/docs/guides/database/connecting-to-postgres).

La cuenta inicial de administrador usa el identificador `74829105`, recepción `48291637` y doctor `62948173`. Las contraseñas se definen en las variables anteriores y no se muestran ni se almacenan aquí. Guarda las credenciales de demo en tu gestor de contraseñas; no las pegues en este chat.

## 2. Crear el Static Site del frontend

En Render, crea **New → Static Site** usando el mismo repositorio y la rama `deploy/render`.

| Ajuste | Valor |
|---|---|
| Root Directory | `frontend` |
| Build Command | `npm ci && npm run build -- --configuration production` |
| Publish Directory | `dist/frontend/browser` |

Después del primer deploy, en **Redirects/Rewrites**, crea estas reglas en este orden:

| Source | Destination | Action |
|---|---|---|
| `/api/*` | `https://<backend>.onrender.com/api/*` | Rewrite |
| `/*` | `/index.html` | Rewrite |

La primera regla mantiene las llamadas API y las cookies de sesión/CSRF en el mismo origen público del navegador. La segunda sirve las rutas del SPA al refrescar una vista. Render admite destinos de rewrite que son URLs públicas completas y aplica las reglas en orden; consulta [Static Site Redirects and Rewrites](https://render.com/docs/redirects-rewrites).

Cuando Render asigne los dominios, actualiza `SIGESMED_FRONTEND_ORIGIN` y `SIGESMED_MP_NOTIFICATION_URL` con los dominios definitivos. Guarda y vuelve a desplegar.

## 3. Pagos con tarjeta y billeteras móviles

Para procesar pagos con tarjeta se requiere un Access Token, una Public Key de la misma aplicación y configurar en Mercado Pago la URL pública del webhook. El secreto de firma que guardes como `SIGESMED_MP_WEBHOOK_SECRET` debe ser exactamente el que Mercado Pago muestra para la aplicación; el valor local usado por las pruebas no sirve como secreto real del webhook.

La URL pública de notificación debe usar HTTPS y terminar exactamente en `/api/v1/pagos/mercadopago/webhook`. La cita no se confirma hasta que SIGESMED reciba y valide la notificación firmada. Usa solo credenciales y medios de pago de prueba; nunca ingreses datos de tarjetas reales.

Yape y Plin no tienen proveedor conectado en este alcance. SIGESMED registra esos pagos como pendientes de verificación y recepción debe validarlos en caja antes de confirmar la cita.

Si dejas vacías las credenciales, el resto del sistema puede iniciar, pero los campos de tarjeta permanecerán deshabilitados y el webhook no estará verificado.

## 4. Comprobaciones posteriores al deploy

1. Espera a que el web service termine su deploy y responde `200` en `/api/v1/health`. El primer request tras reposo puede esperar el cold start.
2. Confirma en los logs que Flyway aplicó V1–V8 al esquema dedicado. No publiques ni compartas logs que contengan configuración.
3. Abre el dominio Static Site y verifica login, paciente, doctor, recepción, administrador, navegación Angular y llamadas `/api/v1` a través de la regla Rewrite.
4. Prueba el flujo de reserva y pago únicamente con cuentas, horarios y medios de pago de prueba del proveedor.
5. Revisa firma válida e inválida del webhook, replay/idempotencia y retorno de Mercado Pago. No cambies reglas de firma para hacer pasar una prueba.
6. Ejecuta la revisión de accesibilidad con lector de pantalla y ZAP pasivo solo sobre los dominios de SIGESMED; no escanees Mercado Pago ni Supabase.
7. Registra los resultados reales en la sección 15 de `docs/VERIFICACION_SPRINT4.md`; no declares aprobado ningún punto no ejecutado.

## Verificación registrada para esta rama

Resultados al 6 de diciembre de 2026. Consulta [la sección 15 de VERIFICACION_SPRINT4.md](VERIFICACION_SPRINT4.md#15-pagos-integrados-y-verificación-en-render-2026-12-06) para el contexto y los límites completos.

| Comprobación | Resultado |
|---|---|
| `mvn verify -f backend/pom.xml` con JDK 21 | 341/341; 0 fallos, 0 errores; JaCoCo líneas 95.57%, ramas 89.04%. |
| `mvn test -Pintegration -f backend/pom.xml` | 2/2 en esquema temporal de `sigesmed_test`; esquema eliminado. URL, credenciales y esquema se asignaron solo al proceso de Maven. |
| Karma | 32/32 con ChromeHeadless fuera del aislamiento. |
| Build Angular producción | Correcto. Advertencias no bloqueantes de Sass `@import` y bundle inicial 363 bytes por encima del límite configurado. |
| Playwright local | 10 aprobadas, 2 omitidas, 0 fallidas en Chrome escritorio, Chrome móvil y Firefox. |
| Health Render / catálogo | Health HTTP 200 (`UP`); especialidades HTTP 200 (6). |
| Carga ligera Render | 15/15 health HTTP 200; p50 400 ms, p95 y máximo 797 ms. Muestra pequeña; la medición previa (concurrencia 3) fue 234/502/529 ms y no constituye benchmark controlado. |
| Playwright contra Render | 10 aprobadas, 2 omitidas y 0 fallidas en Chrome escritorio, Chrome móvil y Firefox. Pasaron integraciones externas en Chrome escritorio, resiliencia, axe-core/teclado/responsive y flujos multirol. Las omisiones corresponden a integraciones externas en móvil y Firefox. |
| ZAP / lector de pantalla | No ejecutados: ZAP, Guidepup y NVDA no están instalados; Docker no tiene daemon disponible. |
| Tarjeta en Render | Pendiente confirmar `SIGESMED_MP_PUBLIC_KEY` y validar el formulario seguro con datos autorizados del proveedor. No se ingresaron tarjetas ni se hizo un cobro. |

Las billeteras Yape y Plin no tienen proveedor conectado; sus registros quedan pendientes para validación en caja. En Playwright remoto se registró Plin pendiente y recepción validó el pago. Solo se usaron datos de prueba; no se cargaron datos clínicos reales ni se usaron tarjetas.
