param(
  [string]$BackendUrl = "http://127.0.0.1:8081",
  [int]$Port = 8081
)

$ErrorActionPreference = "Stop"

function Read-DotEnv {
  $map = @{}
  foreach ($candidate in @(".env", "../.env")) {
    if (Test-Path $candidate) {
      foreach ($line in Get-Content $candidate) {
        $s = $line.Trim()
        if (-not $s -or $s.StartsWith("#") -or -not $s.Contains("=")) { continue }
        $idx = $s.IndexOf("=")
        $map[$s.Substring(0, $idx).Trim()] = $s.Substring($idx + 1).Trim()
      }
      break
    }
  }
  return $map
}

$dotEnv = Read-DotEnv
function Has-Config([string]$name) {
  $envVal = [Environment]::GetEnvironmentVariable($name)
  if (-not [string]::IsNullOrWhiteSpace($envVal)) { return $true }
  if ($dotEnv.ContainsKey($name) -and -not [string]::IsNullOrWhiteSpace($dotEnv[$name])) { return $true }
  return $false
}

Write-Output "=== Verificacion previa Mercado Pago real (sin imprimir credenciales) ==="
Write-Output ("SIGESMED_MP_ACCESS_TOKEN_PRESENTE=" + (Has-Config "SIGESMED_MP_ACCESS_TOKEN"))
Write-Output ("SIGESMED_MP_WEBHOOK_SECRET_PRESENTE=" + (Has-Config "SIGESMED_MP_WEBHOOK_SECRET"))
$allowUnsigned = [Environment]::GetEnvironmentVariable("SIGESMED_MP_PERMITIR_WEBHOOK_SIN_FIRMA")
if ([string]::IsNullOrWhiteSpace($allowUnsigned) -and $dotEnv.ContainsKey("SIGESMED_MP_PERMITIR_WEBHOOK_SIN_FIRMA")) {
  $allowUnsigned = $dotEnv["SIGESMED_MP_PERMITIR_WEBHOOK_SIN_FIRMA"]
}
if ([string]::IsNullOrWhiteSpace($allowUnsigned)) { $allowUnsigned = "false" }
Write-Output ("SIGESMED_MP_PERMITIR_WEBHOOK_SIN_FIRMA=" + $allowUnsigned)

$ngrokCmd = Get-Command ngrok -ErrorAction SilentlyContinue
Write-Output ("NGROK_INSTALADO=" + ($null -ne $ngrokCmd))

try {
  $health = Invoke-RestMethod -Uri "$BackendUrl/api/v1/health" -TimeoutSec 3
  Write-Output ("BACKEND_ACTIVO=" + $health.status)

  try {
    Invoke-RestMethod -Method Post -Uri "$BackendUrl/api/v1/pagos/mercadopago/webhook" `
      -ContentType "application/json" -Body '{"data":{"id":"999999"}}' -TimeoutSec 3 | Out-Null
    Write-Error "FALLO DE SEGURIDAD: webhook sin firma devolvio 2xx!"
    exit 1
  } catch {
    $statusCode = [int]$_.Exception.Response.StatusCode
    Write-Output ("WEBHOOK_SIN_FIRMA_HTTP=" + $statusCode)
    if ($statusCode -ne 401) {
      Write-Error "Se esperaba 401 en webhook sin firma y se obtuvo $statusCode"
      exit 1
    }
  }
} catch {
  Write-Output "BACKEND_ACTIVO=false (levanta Spring Boot en $BackendUrl para probar el 401 del webhook)"
}

Write-Output ""
Write-Output "=== Pasos manuales para probar pago real en Mercado Pago Sandbox ==="
Write-Output "1. Exponer backend local con HTTPS publico: ngrok http $Port"
Write-Output "2. Configurar SIGESMED_MP_WEBHOOK_SECRET en .env (obtener secreto en Developers > Tu app > Webhooks > Configurar notificaciones -> Eventos: Pagos, URL: https://<tu-ngrok>/api/v1/pagos/mercadopago/webhook)"
Write-Output "3. Asegurar SIGESMED_MP_PERMITIR_WEBHOOK_SIN_FIRMA=false y reiniciar backend + frontend"
Write-Output "4. Reservar cita como paciente, pulsar 'Pagar con Mercado Pago Sandbox' y pagar con tarjeta de prueba Sandbox aprobada"
Write-Output "5. Verificar webhook firmado (200 OK) y estado CONFIRMADA en PostgreSQL:"
Write-Output "   SELECT c.id AS cita_id, c.estado, p.estado AS pago_estado, tx.external_id, tx.estado AS tx_estado, tx.monto FROM cita c LEFT JOIN pago p ON p.id = c.pago_id JOIN pago_transaccion tx ON tx.cita_id = c.id ORDER BY tx.creado_en DESC LIMIT 5;"
