# Cuotas de crédito

En Proformas, al convertir una proforma aceptada en venta, elegir Crédito → Pagar en cuotas. El sistema consulta el neto real después de detracciones/retenciones. Distribuir entre 1 y 36 cuotas, editar importes y vencimientos. Deben sumar exactamente el neto, con importes positivos y fechas futuras crecientes. Sin esta opción, se conserva el crédito de un solo vencimiento.

El plan se guarda antes de emitir la factura. El PDF y XML firmado conservan todas las cuotas. Las ventas históricas siguen usando su vencimiento único. La API de venta directa también admite cuotas, aunque el editor visual de esta entrega está en la conversión de proformas.

Cobranza aplica abonos ordinarios a las cuotas más antiguas pendientes y excluye los depósitos de detracción/retención del pago directo de las cuotas. Las notas parciales reducen primero las últimas cuotas, conservando el plan original. Anular un abono recalcula los saldos. El vencimiento operativo de Cobranza es la primera cuota pendiente; la venta conserva la fecha final pactada.

No genera intereses ni modifica automáticamente una factura emitida. Las fechas del cronograma se fijan al registrar la venta.

Migración: scripts/prod/migracion_cuotas_venta.sql crea CUOTAS_VENTA sin cambiar ventas anteriores. Ejecutar como propietario antes de arrancar la nueva versión. Esta entrega se activa únicamente en desarrollo local.

Referencia SUNAT: https://www.sunat.gob.pe/legislacion/superin/2022/anexo-123-2022.pdf (neto pendiente, vencimientos e importes de cuotas).

Validación local: 64 pruebas del backend aprobadas y compilación Angular correcta. PDF de muestra revisado en target/revision-cuotas/factura-cuotas.pdf. La migración scripts/prod/migracion_cuotas_venta.sql se aplicó en Oracle de desarrollo y el backend se reinició correctamente. No se enviaron facturas de prueba a SUNAT.

Referencia: https://www.sunat.gob.pe/legislacion/superin/2022/anexo-123-2022.pdf
