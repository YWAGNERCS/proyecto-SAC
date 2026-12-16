# Ejecutar como administrador de Windows. No modifica el perfil ni desactiva el firewall.
$ErrorActionPreference = 'Stop'
$repoLan = (Resolve-Path (Join-Path $PSScriptRoot '../..')).Path
$accesoLan = Get-Content -LiteralPath (Join-Path $repoLan '.lan/acceso.json') -Raw | ConvertFrom-Json
$direccionLan = [System.Net.IPAddress]::Parse($accesoLan.ip)
if ($direccionLan.AddressFamily -ne [System.Net.Sockets.AddressFamily]::InterNetwork) { throw 'Se requiere IPv4.' }
if ($accesoLan.red -notmatch '^\d+\.\d+\.\d+\.\d+/(1[6-9]|2\d|30)$') { throw 'Subred inválida.' }
$reglaLan = Get-NetFirewallRule -Name 'SGEJD-WiFi-HTTPS' -ErrorAction SilentlyContinue
if ($reglaLan) { Remove-NetFirewallRule -Name 'SGEJD-WiFi-HTTPS' }
New-NetFirewallRule -Name 'SGEJD-WiFi-HTTPS' -DisplayName 'SGE-JD HTTPS solo Wi-Fi local' -Direction Inbound -Action Allow -Protocol TCP -LocalPort 8443 -LocalAddress $accesoLan.ip -RemoteAddress $accesoLan.red -InterfaceType Wireless -Profile Any -Program (Join-Path $repoLan '.lan/caddy.exe') | Out-Null
Write-Output 'Permitido HTTPS 8443 exclusivamente desde la subred Wi-Fi configurada.'
