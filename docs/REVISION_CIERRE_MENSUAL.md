# Revisión del cierre mensual

Se conservan los dos cuadros, el total amarillo y las cuatro hojas del Excel. La fecha original de cada documento se conserva. El periodo contable revisado se guarda aparte, junto con usuario, fecha, sustento y versión.

La tasa RMT del cuadro principal del Excel (P11, amarilla) es editable: escriba el porcentaje, por ejemplo 1 % o 1,5 %. La renta y el total se recalculan dentro del archivo. Si se borra la tasa, estos resultados quedan vacíos. La edición no se importa al sistema; en la pantalla se cambia la tasa antes de pulsar Consultar.

1. En Cierre mensual, consulte el mes. Despliegue «Revisar compras, notas de crédito y saldos anteriores».
2. Busque por mes de emisión. Puede buscar facturas de meses anteriores. Pulse Revisar, elija el periodo contable y explique el sustento. El sistema impide asignar un periodo anterior al documento o un periodo futuro.
3. Para una compra, elija Por revisar, Validado por contabilidad o No genera crédito fiscal. Validado permite todo o parte del IGV, sin superar el importe registrado. Las compras existentes empiezan pendientes: no se validan automáticamente.
4. Para una nota de crédito, confirme el periodo. Se descuenta una sola vez de los documentos originales válidos en producción. No se vuelve a descontar del importe operativo de las ventas, que ya refleja las devoluciones.
5. Registre por separado los saldos disponibles de IGV y renta, sustentados y conciliados con el mes anterior. No se trasladan automáticamente al siguiente mes. Un saldo de IGV no compensa renta. No ingrese detracciones como saldo fiscal: son fondos bancarios, no crédito fiscal por compras.
6. Guarde y descargue el cierre completo. La selección personalizada prorratea el crédito validado por el IGV de las líneas seleccionadas y no aplica los saldos anteriores de todo el mes.

El cuadro comercial conserva ventas operativas y compras. La estimación tributaria utiliza comprobantes y notas aceptados/observados en PRODUCCIÓN, crédito de compras validado y saldos revisados. BETA y SIMULADO no alimentan esta estimación. Los dólares siguen separados, sin determinar renta ni total consolidado hasta acordar la conversión fiscal por documento. No se presentan declaraciones ni se bloquean periodos.

## Despliegue

Ejecute `scripts/prod/migracion_revision_cierre_mensual.sql` como propietario antes de iniciar producción (`ddl-auto=validate`). El instalador de esquema ya incluye esta migración. Desarrollo usa actualización de esquema. No se modifican compras, ventas, stock ni pagos existentes. Administrador y asistente pueden revisar; el historial audita los cambios. El control de versión impide sobrescribir una revisión que otra persona modificó.

## Excel de referencia de Lucy

La copia corregida cambia únicamente J38 y J39 de multiplicar por 1.18 a dividir entre 1.18, y actualiza sus resultados dependientes. Conserva el diseño, pestaña y anotaciones del original. Las referencias rotas preexistentes en la numeración no forman parte de los cálculos corregidos. Esta corrección aritmética no certifica la elegibilidad tributaria de las compras ni sustituye la revisión de Lucy.
