# Funciones puras: no ejecutan Docker ni modifican bases o archivos.
function Test-ResultadoDataPump {
    param([int]$Codigo, [AllowEmptyString()][string]$Registro)
    if ($Codigo -eq 5) {
        throw 'Data Pump terminó con incidencias (código 5). La restauración no está confirmada; revise el registro completo.'
    }
    if ($Codigo -ne 0) { throw "Data Pump falló (código $Codigo). La restauración no está confirmada." }
    if ([string]::IsNullOrWhiteSpace($Registro)) {
        throw 'No se pudo obtener el registro completo de Data Pump. No se puede confirmar la restauración.'
    }
    if ($Registro -match '(?im)^\s*(?:ORA|UDI|LRM|SP2|TNS|PLS)-\d+') {
        throw 'El registro de Data Pump contiene errores de Oracle. La restauración requiere revisión.'
    }
}

function Get-OpcionesRestauracion {
    param([string]$Esquema)
    if ($Esquema -eq 'JDREFRIGERACION') {
        # El propietario ya existe: conservar su cuenta y restaurar sus objetos.
        # Evita ORA-31684 por intentar recrear USER, sin ocultar ningún error.
        return @('table_exists_action=replace', 'exclude=USER')
    }
    return @("remap_schema=JDREFRIGERACION:$Esquema")
}

function Test-ObjetosRestaurados {
    param([int]$CodigoSql, [string[]]$Salida)
    $texto = $Salida -join "`n"
    if ($CodigoSql -ne 0 -or $texto -match '(?im)^\s*(?:ORA|SP2|PLS|TNS)-\d+') {
        throw 'No se pudo consultar el estado del esquema después de restaurar.'
    }
    $filas = [regex]::Matches($texto, '(?m)^\s*SGEJD_VALIDACION\|(\d+)\|(\d+)\|(\d+)\s*$')
    if ($filas.Count -ne 1) { throw 'La comprobación del esquema no devolvió un resultado válido y único.' }
    $tablas = [int]$filas[0].Groups[1].Value
    $invalidos = [int]$filas[0].Groups[2].Value
    $restricciones = [int]$filas[0].Groups[3].Value
    if ($tablas -eq 0) { throw 'El esquema restaurado no tiene tablas. No se confirma la restauración.' }
    if ($invalidos -gt 0) { throw "Quedaron $invalidos objetos inválidos. Revise el esquema antes de usarlo." }
    if ($restricciones -gt 0) { throw "Quedaron $restricciones restricciones deshabilitadas o sin validar. Revise el esquema antes de usarlo." }
    return [pscustomobject]@{ Tablas = $tablas; ObjetosInvalidos = $invalidos; RestriccionesPendientes = $restricciones }
}
