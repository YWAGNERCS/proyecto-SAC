# Restaura un DMP Oracle. Solo confirma éxito tras revisar Data Pump y el esquema.
param(
    [Parameter(Mandatory = $true)][string]$Archivo,
    [ValidatePattern('^[A-Za-z][A-Za-z0-9_]{0,29}$')][string]$Esquema = 'JDREFRIGERACION',
    [ValidateSet('SGE-JD', 'sge-jd-oracle-prod')][string]$Contenedor = 'SGE-JD',
    [string]$CarpetaRegistro = (Join-Path (Resolve-Path "$PSScriptRoot\..\..").Path 'respaldos\restauraciones')
)
$ErrorActionPreference = 'Stop'
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
. "$PSScriptRoot\restauracion_validacion.ps1"
$Esquema = $Esquema.ToUpperInvariant()
$real = $Esquema -eq 'JDREFRIGERACION'
$prod = $Contenedor -eq 'sge-jd-oracle-prod'
$par = $null
$destinoDump = $null
$destinoPar = $null
$registroLocal = $null
$salida = 1

function Invoke-DockerRequerido {
    param([string[]]$Argumentos, [string]$Descripcion)
    # PS 5.1 transforma stderr nativo en ErrorRecord, incluso para avisos.
    # Siempre comprobar el código del proceso; no perderlo con el siguiente comando.
    $ErrorActionPreference = 'Continue'
    $resultado = @(& docker @Argumentos 2>&1)
    $codigoDocker = $LASTEXITCODE
    if ($codigoDocker -ne 0) { throw "$Descripcion (Docker: código $codigoDocker)." }
    return $resultado
}

try {
    $origen = Get-Item -LiteralPath $Archivo
    if ($origen.PSIsContainer -or $origen.Length -eq 0) { throw 'Seleccione un archivo DMP existente y no vacío.' }
    if ($Esquema -in @('SYS','SYSTEM','PDBADMIN','JD_APP','JD_REPORTES')) { throw 'Ese esquema no es un destino de restauración permitido.' }
    $estado = Invoke-DockerRequerido -Argumentos @('inspect','-f','{{.State.Running}}',$Contenedor) -Descripcion 'No se pudo consultar Oracle'
    if (($estado -join '').Trim() -ne 'true') { throw 'Oracle está apagado. Enciéndalo antes de restaurar.' }
    if ($real) {
        if ($prod) {
            $backend = Invoke-DockerRequerido -Argumentos @('inspect','-f','{{.State.Running}}','sge-jd-backend-prod') -Descripcion 'No se pudo comprobar el backend de producción'
            if (($backend -join '').Trim() -eq 'true') { throw 'Apague el backend de producción antes de restaurar.' }
        } elseif (Get-NetTCPConnection -LocalPort 8080 -State Listen -ErrorAction SilentlyContinue) {
            throw 'Apague el backend de desarrollo antes de restaurar.'
        }
        $donde = if ($prod) { 'de PRODUCCIÓN' } else { 'de desarrollo' }
        Write-Host "Esto REEMPLAZA los datos actuales $donde por los de $($origen.Name)." -ForegroundColor Red
        if ((Read-Host 'Escriba RESTAURAR para continuar') -cne 'RESTAURAR') { Write-Host 'Cancelado. No se cambió nada.'; exit 0 }
        & "$PSScriptRoot\respaldar_sgejd.ps1" -Contenedor $Contenedor -Nombre ('sgejd_antes_de_restaurar_' + (Get-Date -Format 'yyyyMMdd_HHmmss'))
        if ($LASTEXITCODE -ne 0) { throw 'Sin un respaldo correcto de lo actual no se restaura.' }
    }

    $dir = ((Invoke-DockerRequerido -Argumentos @('exec',$Contenedor,'bash','-c','ls -d /opt/oracle/admin/FREE/dpdump/*/ | head -1') -Descripcion 'No se encontró DATA_PUMP_DIR') -join '').Trim()
    if ($dir -notmatch '^/opt/oracle/admin/FREE/dpdump/[A-Fa-f0-9]+/$') { throw 'La ruta de Data Pump no corresponde al destino esperado. No se copió el respaldo.' }
    $nombre = 'restaurar_' + (Get-Date -Format 'yyyyMMdd_HHmmss') + '_' + ([guid]::NewGuid().ToString('N').Substring(0,8))
    New-Item -ItemType Directory -Force -Path $CarpetaRegistro | Out-Null
    $registroLocal = Join-Path $CarpetaRegistro "$nombre.log"
    $consolaLocal = Join-Path $CarpetaRegistro "$nombre.consola.log"
    $validacionLocal = Join-Path $CarpetaRegistro "$nombre.validacion.log"
    $destinoDump = "$dir$nombre.dmp"
    $destinoPar = "/tmp/$nombre.par"
    Invoke-DockerRequerido -Argumentos @('cp',$origen.FullName,"${Contenedor}:$destinoDump") -Descripcion 'No se pudo copiar el DMP' | Out-Null
    Invoke-DockerRequerido -Argumentos @('exec','-u','root',$Contenedor,'chown','oracle:oinstall',$destinoDump) -Descripcion 'No se pudieron preparar los permisos del DMP' | Out-Null
    $opciones = (Get-OpcionesRestauracion -Esquema $Esquema) -join "`n"
    $par = Join-Path $env:TEMP "$nombre.par"
    [IO.File]::WriteAllText($par, "userid=`"/ as sysdba`"`ndirectory=DATA_PUMP_DIR`ndumpfile=$nombre.dmp`nlogfile=$nombre.log`nschemas=JDREFRIGERACION`n$opciones`n")
    Invoke-DockerRequerido -Argumentos @('cp',$par,"${Contenedor}:$destinoPar") -Descripcion 'No se pudo preparar el archivo de parámetros' | Out-Null
    Write-Host "Restaurando en $Esquema ..." -ForegroundColor Cyan
    $ErrorActionPreference = 'Continue'
    $consola = @(& docker exec -e ORACLE_PDB_SID=FREEPDB1 -e NLS_LANG=AMERICAN_AMERICA.AL32UTF8 $Contenedor impdp "parfile=$destinoPar" 2>&1)
    $codigoImportacion = $LASTEXITCODE
    $ErrorActionPreference = 'Stop'
    $consola | Out-File -LiteralPath $consolaLocal -Encoding UTF8
    # Conservar el registro COMPLETO, incluso cuando impdp haya devuelto 5 o 1.
    Invoke-DockerRequerido -Argumentos @('cp',"${Contenedor}:$dir$nombre.log",$registroLocal) -Descripcion 'No se pudo recuperar el registro completo de Data Pump' | Out-Null
    $registro = Get-Content -LiteralPath $registroLocal -Raw
    Test-ResultadoDataPump -Codigo $codigoImportacion -Registro $registro

    # Comprobación de metadatos de solo lectura: no recompila ni modifica objetos.
    $sql = @"
whenever sqlerror exit failure
set pagesize 0 feedback off heading off verify off echo off linesize 200
select 'SGEJD_VALIDACION|' ||
 (select count(*) from dba_tables where owner='$Esquema') || '|' ||
 (select count(*) from dba_objects where owner='$Esquema' and status='INVALID') || '|' ||
 (select count(*) from dba_constraints where owner='$Esquema' and (status<>'ENABLED' or validated<>'VALIDATED'))
from dual;
exit
"@
    $ErrorActionPreference = 'Continue'
    $verificacion = @($sql | & docker exec -i -e ORACLE_PDB_SID=FREEPDB1 $Contenedor sqlplus -s / as sysdba 2>&1)
    $codigoSql = $LASTEXITCODE
    $ErrorActionPreference = 'Stop'
    $verificacion | Out-File -LiteralPath $validacionLocal -Encoding UTF8
    $estadoEsquema = Test-ObjetosRestaurados -CodigoSql $codigoSql -Salida @($verificacion | ForEach-Object { "$_" })
    $salida = 0
} catch {
    Write-Host "RESTAURACIÓN NO CONFIRMADA: $($_.Exception.Message)" -ForegroundColor Red
    if ($registroLocal) { Write-Host "Consulte los registros completos en $CarpetaRegistro. No use la base hasta revisar el resultado." -ForegroundColor Yellow }
} finally {
    if ($par -and (Test-Path -LiteralPath $par)) { Remove-Item -LiteralPath $par -Force -ErrorAction SilentlyContinue }
    # Solo las copias temporales creadas por esta ejecución; nunca el DMP original.
    if ($destinoPar) {
        $ErrorActionPreference = 'Continue'
        & docker exec -u root $Contenedor rm -f -- $destinoPar $destinoDump *> $null
    }
}
if ($salida -ne 0) { exit $salida }
Write-Host "Restauración completada sin errores reportados. Esquema: $Esquema; tablas: $($estadoEsquema.Tablas); objetos inválidos: 0; restricciones pendientes: 0." -ForegroundColor Green
Write-Host "Registro completo: $registroLocal"
