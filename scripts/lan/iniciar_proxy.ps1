$ErrorActionPreference = 'Stop'
$repoLan = (Resolve-Path (Join-Path $PSScriptRoot '../..')).Path
$rutaLan = Join-Path $repoLan '.lan'
$exeLan = Join-Path $rutaLan 'caddy.exe'
$manifiestoLan = Get-Content (Join-Path $rutaLan 'binario.json') -Raw | ConvertFrom-Json
if ((Get-FileHash -LiteralPath $exeLan -Algorithm SHA256).Hash.ToLowerInvariant() -ne $manifiestoLan.sha256) { throw 'El binario no coincide con el verificado.' }
$puertoLan = Get-NetTCPConnection -LocalPort 8443 -State Listen -ErrorAction SilentlyContinue
if ($puertoLan) { throw 'El puerto 8443 ya está en uso. Revise antes de iniciar otro proceso.' }
$procesoLan = Start-Process -FilePath $exeLan -ArgumentList @('run','--config',"`"$(Join-Path $rutaLan 'Caddyfile')`"",'--adapter','caddyfile') -WorkingDirectory $repoLan -WindowStyle Hidden -RedirectStandardOutput (Join-Path $rutaLan 'proxy.log') -RedirectStandardError (Join-Path $rutaLan 'proxy-error.log') -PassThru
$procesoLan.Id | Set-Content (Join-Path $rutaLan 'proxy.pid')
Write-Output "Proxy Wi-Fi iniciado (PID $($procesoLan.Id))."
