param([switch]$Simular)
$repoLan = (Resolve-Path (Join-Path $PSScriptRoot '../..')).Path
$archivoPidLan = Join-Path $repoLan '.lan/proxy.pid'
if (Test-Path -LiteralPath $archivoPidLan) {
    $procesoLan = Get-CimInstance Win32_Process -Filter "ProcessId=$([int](Get-Content -LiteralPath $archivoPidLan))" -ErrorAction SilentlyContinue
    if ($procesoLan -and $procesoLan.ExecutablePath -eq (Join-Path $repoLan '.lan/caddy.exe')) {
        if ($Simular) { Write-Output 'Apagaría el proxy HTTPS de Wi-Fi.' }
        else { Stop-Process -Id $procesoLan.ProcessId -ErrorAction Stop; Remove-Item -LiteralPath $archivoPidLan }
    }
}
