# Primero: preparar_lan.py, compilar configuración lan y permitir_wifi.ps1 como administrador.
$ErrorActionPreference = 'Stop'
$repoLan = (Resolve-Path (Join-Path $PSScriptRoot '../..')).Path
$rutaLan = Join-Path $repoLan '.lan'
$accesoLan = Get-Content (Join-Path $rutaLan 'acceso.json') -Raw | ConvertFrom-Json
if (-not (Get-NetIPAddress -AddressFamily IPv4 -ErrorAction SilentlyContinue | Where-Object IPAddress -eq $accesoLan.ip)) { throw 'La IP cambió: vuelva a preparar el acceso Wi-Fi.' }
Push-Location $repoLan
try {
    docker start SGE-JD | Out-Null
    if ($LASTEXITCODE -ne 0) { throw 'No se pudo iniciar Oracle.' }
    docker compose -f docker-compose.yml -f .lan/keycloak.yml up -d keycloak-db keycloak
    if ($LASTEXITCODE -ne 0) { throw 'No se pudo iniciar Keycloak.' }
    $javaLan = @(Get-CimInstance Win32_Process | Where-Object { $_.Name -eq 'java.exe' -and $_.CommandLine -match 'com.bomerp.BomerpApplication' })
    if ($javaLan -and -not ($javaLan.CommandLine -match 'dev,lan')) { throw 'El backend está abierto sin Wi-Fi. Apague el sistema con detener_sgejd.bat y repita este inicio.' }
    if (-not $javaLan) {
        $env:SGEJD_LAN_ORIGIN = $accesoLan.origen
        $env:JAVA_TOOL_OPTIONS = "-Djava.io.tmpdir=$($repoLan.Replace('\','/'))/.lan"
        $argumentosLan = '-NoProfile -Command "mvn -B -ntp spring-boot:run ''-Dspring-boot.run.arguments=--spring.profiles.active=dev,lan --app.facturacion.modo=simulado --app.correo.revision-inicial-ms=21600000 --app.facturacion.reintento-inicial-ms=21600000 --app.recordatorios.cron=-''"'
        Start-Process powershell.exe -ArgumentList $argumentosLan -WorkingDirectory $repoLan -WindowStyle Hidden -RedirectStandardOutput (Join-Path $rutaLan 'backend.log') -RedirectStandardError (Join-Path $rutaLan 'backend-error.log') | Out-Null
    }
    if (-not (Get-NetTCPConnection -LocalPort 8443 -State Listen -ErrorAction SilentlyContinue)) { & (Join-Path $PSScriptRoot 'iniciar_proxy.ps1') }
    Write-Output "Acceso Wi-Fi: $($accesoLan.origen). El backend puede tardar en iniciar; vea .lan/backend.log."
} finally { Pop-Location }
