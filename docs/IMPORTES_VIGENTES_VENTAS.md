# Importes vigentes en Ventas

El reporte conserva el total, las líneas y el comprobante originales. Muestra separadamente el crédito de devoluciones, el importe comercial vigente, los pagos registrados y el saldo pendiente. La cantidad devuelta y su base se obtienen de las líneas guardadas en las notas, por identificador de detalle de venta; no se recalculan usando precios actuales ni se confunden productos repetidos.

Los totales del filtro y la ordenación utilizan el importe vigente. Una venta anulada o cerrada por devolución total tiene importe vigente cero. La exportación incluye columnas originales, devoluciones e importe vigente, y el detalle identifica cantidades devueltas/conservadas. Los comprobantes PDF/XML originales permanecen intactos.

Verificación: caso ficticio de aire S/ 1,800 y aislamiento S/ 13 sin IGV. Total original S/ 2,139.34; devolución S/ 15.34; vigente S/ 2,124; pago S/ 2,124; saldo cero. Se comprobó el reporte, las cantidades, el total del filtro y el Excel.

Validación: 27 pruebas del backend y 80 de Angular aprobadas; compilación correcta. Backend local reiniciado y saludable. Lectura posterior de la venta #490: crédito de devolución 15.34 y pagos vigentes 2124, conservados sin modificaciones.

Cierre mensual: las filas VENTA y el resumen operativo también utilizan base, IGV e importe vigentes tras las devoluciones acumuladas al consultar. Los COMPROBANTES mantienen los importes originales; las NOTAS_CREDITO se restan por fecha de emisión únicamente en su bloque fiscal y se mantiene la exclusión de BETA. Cada bloque se calcula por separado, sin restar otra vez las notas al neto operativo. Se verificaron devolución parcial, completa, monedas/ambientes y notas de otro periodo: 15 pruebas aprobadas y compilación Angular correcta.
