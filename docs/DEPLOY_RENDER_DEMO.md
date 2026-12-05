# Despliegue de demo SIGESMED en Render

## Alcance y protección de datos

Esta rama prepara una demo pública con cuentas, médicos, horarios y catálogos sintéticos. No registra pacientes ni citas al iniciar. No uses información real de pacientes, documentos, pagos ni atenciones clínicas en esta demo.

El plan gratuito de Render es para pruebas y demostraciones, no para aplicaciones clínicas en producción. Sus web services se suspenden tras 15 minutos sin tráfico, tardan alrededor de un minuto en volver a iniciar, pueden reiniciarse y tienen sistema de archivos efímero. Por ello la aplicación usa una base PostgreSQL externa y un esquema dedicado. Consulta [las limitaciones del plan gratuito de Render](https://render.com/docs/free).

El servicio aún requiere configuración manual en el Dashboard de Render. No se han creado servicios ni se ha activado ningún dominio público desde el repositorio.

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
| `SIGESMED_MP_ACCESS_TOKEN` | Access Token de **Mercado Pago Sandbox**, solo si vas a probar Checkout Pro. |
| `SIGESMED_MP_WEBHOOK_SECRET` | Clave de firma configurada en Mercado Pago para ese webhook. No uses aquí el secreto local de pruebas: no es la clave de Mercado Pago. |
| `SIGESMED_MP_PERMITIR_WEBHOOK_SIN_FIRMA` | `false` (también es el valor forzado por `prod`). |
| `SIGESMED_MP_RETURN_URL` | La misma URL HTTPS del Static Site, sin barra final. El backend agrega la ruta de retorno de pago. |
| `SIGESMED_MP_ALLOWED_RETURN_HOSTS` | Solo el hostname del Static Site, sin `https://` ni ruta. |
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

Cuando Render asigne los dominios, vuelve al Environment del backend y actualiza `SIGESMED_FRONTEND_ORIGIN`, `SIGESMED_MP_RETURN_URL`, `SIGESMED_MP_ALLOWED_RETURN_HOSTS` y `SIGESMED_MP_NOTIFICATION_URL` con los dominios definitivos. Guarda y vuelve a desplegar.

## 3. Mercado Pago Sandbox

Para probar el pago remoto se requiere un Access Token Sandbox y configurar en Mercado Pago la URL pública del webhook. El secreto de firma que guardes como `SIGESMED_MP_WEBHOOK_SECRET` debe ser exactamente el que Mercado Pago muestra para la aplicación; el valor local usado por las pruebas no sirve como secreto real del webhook.

La URL pública de notificación debe usar HTTPS y terminar exactamente en `/api/v1/pagos/mercadopago/webhook`. Las URLs de retorno salen de `SIGESMED_MP_RETURN_URL` y quedan restringidas al host indicado por `SIGESMED_MP_ALLOWED_RETURN_HOSTS`. No actives pagos reales ni uses tarjetas reales en pruebas.

Si todavía no tienes las credenciales Sandbox, puedes dejar esas variables sin configurar. El resto del sistema debe arrancar, pero el pago con Mercado Pago, el webhook público y su retorno no quedarán verificados.

## 4. Comprobaciones posteriores al deploy

1. Espera a que el web service termine su deploy y responde `200` en `/api/v1/health`. El primer request tras reposo puede esperar el cold start.
2. Confirma en los logs que Flyway aplicó V1–V7 al esquema dedicado. No publiques ni compartas logs que contengan configuración.
3. Abre el dominio Static Site y verifica login, paciente, doctor, recepción, administrador, navegación Angular y llamadas `/api/v1` a través de la regla Rewrite.
4. Prueba el flujo de reserva y pago únicamente con cuentas, horarios y medios Sandbox sintéticos.
5. Revisa firma válida e inválida del webhook, replay/idempotencia y retorno de Mercado Pago. No cambies reglas de firma para hacer pasar una prueba.
6. Ejecuta la revisión de accesibilidad con lector de pantalla y ZAP pasivo solo sobre los dominios de SIGESMED; no escanees Mercado Pago ni Supabase.
7. Registra los resultados reales en la sección 15 de `docs/VERIFICACION_SPRINT4.md`; no declares aprobado ningún punto no ejecutado.

## Preflight local de esta rama

Resultados obtenidos antes de pedir la configuración manual de Render:

| Comprobación | Resultado |
|---|---|
| `mvn verify -f backend/pom.xml` | 324/324; 0 fallos/errores; JaCoCo líneas 95.37%, ramas 89.09%. |
| `mvn test -Pintegration` | 2/2 en esquema temporal de `sigesmed_test`; esquema eliminado. |
| Karma | 31/31 en ChromeHeadless. |
| Build Angular producción | Correcto; el bundle usa `/api/v1` y no contiene el puerto local `8081`. |
| Webhook local | 8/8: seis casos con secreto y dos fail-closed sin secreto. |
| Playwright local | No aprobado: los casos de resiliencia y accesibilidad en Chrome desktop agotaron el timeout de 180 s; la suite se detuvo antes del flujo multirol Sprint 4. Hace falta revisar ese bloqueo antes de declarar E2E verde. |
| Construcción Docker local | No completada: Docker Desktop no permitió conexión al motor Linux (`dockerDesktopLinuxEngine`). Render construye remotamente el Dockerfile, pero la imagen todavía no ha sido validada localmente. |

Estos resultados son de entorno local; no prueban Render, llamadas reales de Mercado Pago, RENIEC/Gemini, carga pública, NVDA ni ZAP. La ejecución remota queda pendiente de crear los dos servicios y completar sus variables en el Dashboard.
