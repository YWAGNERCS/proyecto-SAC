# Prueba el script real con Docker completamente simulado. Nunca llama Oracle.
param([string]$Escenario = '', [string]$Raiz = '')
$ErrorActionPreference = 'Stop'
[Console]::OutputEncoding = [Text.Encoding]::UTF8
$scriptRestaurar = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..\restaurar_sgejd.ps1'))

if ($Escenario) {
    $global:casoRestauracion = $Escenario
    $global:raizRestauracion = $Raiz
    function global:docker {
        $argumentos = @($args)
        Add-Content -LiteralPath (Join-Path $global:raizRestauracion 'docker-simulado.log') -Value ($argumentos -join ' ')
        $global:LASTEXITCODE = 0
        if ($argumentos[0] -eq 'inspect') { return 'true' }
        if ($argumentos[0] -eq 'cp') {
            if ($argumentos[1] -like 'SGE-JD:*') {
                if ($global:casoRestauracion -eq 'sin-registro') { $global:LASTEXITCODE = 1; return }
                $texto = if ($global:casoRestauracion -eq 'error-en-registro') { 'ORA-39083: Object type failed to create' } else { 'Job completed successfully' }
                Set-Content -LiteralPath $argumentos[2] -Value $texto -Encoding UTF8
            } elseif ($global:casoRestauracion -eq 'copia-fallida') { $global:LASTEXITCODE = 1 }
            return
        }
        if ($argumentos -contains 'bash') { return '/opt/oracle/admin/FREE/dpdump/0123456789ABCDEF0123456789ABCDEF/' }
        if ($argumentos -contains 'chown' -or $argumentos -contains 'rm') { return }
        if ($argumentos -contains 'impdp') {
            if ($global:casoRestauracion -eq 'codigo-5') { $global:LASTEXITCODE = 5 }
            if ($global:casoRestauracion -eq 'codigo-1') { $global:LASTEXITCODE = 1 }
            return 'Salida de importación simulada'
        }
        if ($argumentos -contains 'sqlplus') {
            switch ($global:casoRestauracion) {
                'sin-tablas' { return 'SGEJD_VALIDACION|0|0|0' }
                'objeto-invalido' { return 'SGEJD_VALIDACION|42|1|0' }
                'restriccion-invalida' { return 'SGEJD_VALIDACION|42|0|1' }
                'sql-fallido' { $global:LASTEXITCODE=1; return 'ORA-00942: table does not exist' }
                'sql-sin-marcador' { return 'Texto no interpretable' }
                default { return 'SGEJD_VALIDACION|42|0|0' }
            }
        }
        throw 'La prueba intentó una operación Docker que no está simulada.'
    }
    & $scriptRestaurar -Archivo (Join-Path $Raiz 'origen.dmp') -Esquema JD_VERIF -Contenedor SGE-JD -CarpetaRegistro (Join-Path $Raiz 'registros')
    exit $LASTEXITCODE
}

$shell = if (Get-Command powershell.exe -ErrorAction SilentlyContinue) { 'powershell.exe' } else { 'pwsh' }
$temporal = [IO.Path]::GetFullPath([IO.Path]::GetTempPath())
$raizPruebas = Join-Path $temporal ('sgejd-restauracion-test-' + [guid]::NewGuid().ToString('N'))
. (Join-Path (Split-Path -Parent $PSScriptRoot) 'restauracion_validacion.ps1')
$opcionesReal = @(Get-OpcionesRestauracion -Esquema JDREFRIGERACION)
if ($opcionesReal -notcontains 'table_exists_action=replace' -or $opcionesReal -notcontains 'exclude=USER') {
    throw 'La restauración real debe conservar el propietario y reemplazar sus tablas.'
}
if (@(Get-OpcionesRestauracion -Esquema JD_VERIF) -contains 'exclude=USER') {
    throw 'La copia de revisión debe poder crear su esquema independiente.'
}
try {
    New-Item -ItemType Directory -Path $raizPruebas | Out-Null
    foreach ($caso in @('correcto','codigo-5','codigo-1','sin-registro','error-en-registro','sin-tablas','objeto-invalido','restriccion-invalida','sql-fallido','sql-sin-marcador','copia-fallida')) {
        $carpeta = Join-Path $raizPruebas $caso
        New-Item -ItemType Directory -Path $carpeta | Out-Null
        $original = Join-Path $carpeta 'origen.dmp'
        [IO.File]::WriteAllBytes($original, [byte[]]@(1,2,3))
        $hash = (Get-FileHash -LiteralPath $original).Hash
        $ErrorActionPreference = 'Continue'
        $salida = @(& $shell -NoProfile -ExecutionPolicy Bypass -File $PSCommandPath -Escenario $caso -Raiz $carpeta 2>&1)
        $codigo = $LASTEXITCODE
        $ErrorActionPreference = 'Stop'
        $texto = $salida -join "`n"
        $anuncioExito = $texto -match 'Restauraci.n completada sin errores reportados'
        if ($caso -eq 'correcto') {
            if ($codigo -ne 0 -or -not $anuncioExito) { throw "Falló la restauración simulada correcta: $texto" }
        } else {
            if ($codigo -eq 0 -or $anuncioExito) { throw "El caso $caso anunció éxito indebidamente: $texto" }
        }
        if ((Get-FileHash -LiteralPath $original).Hash -ne $hash) { throw "Se modificó el DMP original en $caso" }
        if ($caso -in @('codigo-5','codigo-1','error-en-registro')) {
            if (-not (Get-ChildItem -LiteralPath (Join-Path $carpeta 'registros') -Filter '*.log')) { throw 'No se conservó el registro completo.' }
            if ((Get-Content -LiteralPath (Join-Path $carpeta 'docker-simulado.log') -Raw) -match 'sqlplus') { throw 'No debe comprobarse como correcta una importación fallida.' }
        }
        Write-Host "OK: $caso"
    }
    Write-Host '11 escenarios aprobados. Docker y Oracle simulados; no se restauraron datos reales.'
} finally {
    # Verificar el destino absoluto antes del único borrado recursivo.
    $resuelta = [IO.Path]::GetFullPath($raizPruebas)
    $prefijo = $temporal.TrimEnd([IO.Path]::DirectorySeparatorChar) + [IO.Path]::DirectorySeparatorChar + 'sgejd-restauracion-test-'
    if (-not $resuelta.StartsWith($prefijo, [StringComparison]::OrdinalIgnoreCase)) { throw 'La carpeta de prueba está fuera del temporal permitido.' }
    if (Test-Path -LiteralPath $resuelta) { Remove-Item -LiteralPath $resuelta -Recurse -Force }
}

# Los escenarios negativos dejan LASTEXITCODE distinto de cero a propósito.
# El wrapper de GitHub Actions propaga ese valor si no finalizamos explícitamente.
# Solo llegamos aquí después de validar todos los casos y limpiar sus temporales.
exit 0
