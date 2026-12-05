<#
 Verifica de punta a punta, contra un backend REAL en localhost, el webhook de Mercado Pago
 firmado LOCALMENTE (manifiesto y HMAC-SHA256 definidos por Mercado Pago).
 No contiene secretos: el secreto se lee de $env:SIGESMED_MP_WEBHOOK_SECRET y nunca se imprime.
 Limites: NO prueba la entrega desde los servidores de Mercado Pago ni el retorno back_urls (requieren URL publica).
#>
param(
  [string]$BackendUrl = "http://127.0.0.1:8081",
  [string]$PaymentId = "192332534707",
  [ValidateSet("all-with-secret", "no-secret")][string]$Mode = "all-with-secret",
  [string]$PgSchema = "",
  [int]$PgPort = 5433,
  [string]$PgDatabase = "sigesmed_test",
  [long]$CitaId = 1
)

$ErrorActionPreference = "Stop"
if ($PaymentId -notmatch '^\d{1,120}$') { throw "PaymentId debe ser numérico." }
if ($CitaId -lt 1) { throw "CitaId debe ser un entero positivo." }
$psql = (Get-Command psql.exe -ErrorAction SilentlyContinue | Select-Object -First 1 -ExpandProperty Source)
if (-not $psql) {
  $psql = Get-ChildItem "C:\Program Files\PostgreSQL\*\bin\psql.exe" -ErrorAction SilentlyContinue |
    Sort-Object { [int]($_.Directory.Parent.Name -replace '(\d+).*$', '$1') } -Descending |
    Select-Object -First 1 -ExpandProperty FullName
}
if (-not [string]::IsNullOrWhiteSpace($PgSchema)) {
  if ($PgSchema -notmatch '^[A-Za-z_][A-Za-z0-9_]*$') {
    throw "El nombre del esquema PostgreSQL no es válido."
  }
  if (-not $psql -or -not (Test-Path -LiteralPath $psql)) {
    throw "No se encontró psql.exe. Instala PostgreSQL o agrega psql al PATH."
  }
}
$secret = $env:SIGESMED_MP_WEBHOOK_SECRET
if ($Mode -eq "all-with-secret" -and [string]::IsNullOrWhiteSpace($secret)) {
  Write-Error "Define SIGESMED_MP_WEBHOOK_SECRET (solo para esta prueba) en el entorno."
  exit 2
}

function New-MpSignature([string]$Secret, [string]$DataId, [string]$RequestId, [long]$Ts) {
  $manifest = "id:$DataId;request-id:$RequestId;ts:$Ts;"
  $hmac = New-Object System.Security.Cryptography.HMACSHA256
  $hmac.Key = [Text.Encoding]::UTF8.GetBytes($Secret)
  $hex = ($hmac.ComputeHash([Text.Encoding]::UTF8.GetBytes($manifest)) | ForEach-Object { $_.ToString("x2") }) -join ""
  return "ts=$Ts,v1=$hex"
}

function Invoke-WebhookCase([hashtable]$Headers) {
  $uri = "$BackendUrl/api/v1/pagos/mercadopago/webhook?data.id=$PaymentId"
  $body = '{"type":"payment","action":"payment.updated","data":{"id":"' + $PaymentId + '"}}'
  try {
    $r = Invoke-WebRequest -Uri $uri -Method Post -Headers $Headers -ContentType "application/json" -Body $body -UseBasicParsing -TimeoutSec 20
    return [int]$r.StatusCode
  } catch {
    if ($_.Exception.Response) { return [int]$_.Exception.Response.StatusCode }
    throw
  }
}

function Get-DbState {
  if ([string]::IsNullOrWhiteSpace($PgSchema)) { return $null }
  $dbPassword = $env:SIGESMED_TEST_DB_PASSWORD
  if ([string]::IsNullOrWhiteSpace($dbPassword)) { $dbPassword = $env:PGPASSWORD }
  if ([string]::IsNullOrWhiteSpace($dbPassword)) {
    throw "Define SIGESMED_TEST_DB_PASSWORD o PGPASSWORD en el entorno para consultar PostgreSQL."
  }
  $dbUsername = $env:SIGESMED_TEST_DB_USERNAME
  if ([string]::IsNullOrWhiteSpace($dbUsername)) { $dbUsername = $env:PGUSER }
  if ([string]::IsNullOrWhiteSpace($dbUsername)) { $dbUsername = "postgres" }
  $previousPassword = $env:PGPASSWORD
  $q = "SELECT (SELECT estado FROM $PgSchema.cita WHERE id=$CitaId) || '|' || (SELECT COUNT(*) FROM $PgSchema.pago_transaccion WHERE estado='APROBADO') || '|' || (SELECT COUNT(*) FROM $PgSchema.pago_transaccion) || '|' || (SELECT COUNT(*) FROM $PgSchema.pago)"
  try {
    $env:PGPASSWORD = $dbPassword
    $out = (& $psql -X -h 127.0.0.1 -p $PgPort -U $dbUsername -d $PgDatabase -v ON_ERROR_STOP=1 -t -A -c $q).Trim()
    if ($LASTEXITCODE -ne 0) { throw "No se pudo consultar el estado de la cita en PostgreSQL." }
    $p = $out.Split("|")
    if ($p.Count -ne 4) { throw "La consulta devolvió un estado PostgreSQL inesperado." }
    return [PSCustomObject]@{ Cita = $p[0]; Aprobados = [int]$p[1]; Tx = [int]$p[2]; Pago = [int]$p[3] }
  } finally {
    $env:PGPASSWORD = $previousPassword
  }
}

$results = @()
function Add-Result([string]$Name, [int]$Expected, [int]$Http, $Db, [string]$ExpCita, [int]$ExpAprobados, [int]$ExpTx, [int]$ExpPago) {
  $ok = ($Http -eq $Expected)
  if ($Db) { $ok = $ok -and ($Db.Cita -eq $ExpCita) -and ($Db.Aprobados -eq $ExpAprobados) -and ($Db.Tx -eq $ExpTx) -and ($Db.Pago -eq $ExpPago) }
  $script:results += [PSCustomObject]@{
    Caso = $Name; Esperado = $Expected; HTTP = $Http
    Cita = $(if ($Db) { $Db.Cita } else { "n/a" }); APROBADO = $(if ($Db) { $Db.Aprobados } else { "n/a" })
    TxTotal = $(if ($Db) { $Db.Tx } else { "n/a" }); Pago = $(if ($Db) { $Db.Pago } else { "n/a" }); OK = $ok
  }
}

$now = [DateTimeOffset]::UtcNow.ToUnixTimeSeconds()
$reqId = [guid]::NewGuid().ToString()

if ($Mode -eq "all-with-secret") {
  $valid = New-MpSignature $secret $PaymentId $reqId $now
  $tampered = $valid.Substring(0, $valid.Length - 1) + $(if ($valid[-1] -eq "0") { "1" } else { "0" })

  $h = Invoke-WebhookCase @{ "x-signature" = $tampered; "x-request-id" = $reqId }
  Add-Result "1 firma alterada" 401 $h (Get-DbState) "RESERVADA" 0 0 0

  $old = $now - 600
  $h = Invoke-WebhookCase @{ "x-signature" = (New-MpSignature $secret $PaymentId $reqId $old); "x-request-id" = $reqId }
  Add-Result "2 ts hace 10 min (firma correcta)" 401 $h (Get-DbState) "RESERVADA" 0 0 0

  $fut = $now + 600
  $h = Invoke-WebhookCase @{ "x-signature" = (New-MpSignature $secret $PaymentId $reqId $fut); "x-request-id" = $reqId }
  Add-Result "3 ts futuro +10 min (firma correcta)" 401 $h (Get-DbState) "RESERVADA" 0 0 0

  $h = Invoke-WebhookCase @{ "x-request-id" = $reqId }
  Add-Result "4 sin cabecera x-signature" 401 $h (Get-DbState) "RESERVADA" 0 0 0

  $h = Invoke-WebhookCase @{ "x-signature" = $valid; "x-request-id" = $reqId }
  Add-Result "5 firma valida y ts actual" 200 $h (Get-DbState) "CONFIRMADA" 1 1 1

  $h = Invoke-WebhookCase @{ "x-signature" = $valid; "x-request-id" = $reqId }
  Add-Result "6 mismo aviso repetido" 200 $h (Get-DbState) "CONFIRMADA" 1 1 1
} else {
  $h = Invoke-WebhookCase @{ "x-request-id" = $reqId }
  Add-Result "7a sin secreto, sin firma" 401 $h (Get-DbState) "RESERVADA" 0 0 0
  $fake = "ts=$now,v1=" + ("0" * 64)
  $h = Invoke-WebhookCase @{ "x-signature" = $fake; "x-request-id" = $reqId }
  Add-Result "7b sin secreto, firma arbitraria" 401 $h (Get-DbState) "RESERVADA" 0 0 0
}

$results | Format-Table -AutoSize | Out-String | Write-Output
if ($results | Where-Object { -not $_.OK }) {
  Write-Output "RESULTADO: FALLO"
  exit 1
}
Write-Output "RESULTADO: TODOS LOS CASOS COMO SE ESPERABA"
