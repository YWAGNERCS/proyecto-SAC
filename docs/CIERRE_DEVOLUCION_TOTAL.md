# Cierre de una venta totalmente devuelta

## Para la oficina

Si quedan artículos o importes por devolver, usar «Registrar devolución». Si ya se devolvió todo, el reporte muestra «Devolución total por cerrar» y «Sin saldo: compensado por devolución». El botón «Cerrar devolución total» abre una confirmación con motivo obligatorio y explica la cancelación de visitas pendientes y órdenes programadas. No afirma que se recibió dinero.

Al confirmar, se conservan las notas de crédito, el stock ya reingresado y los reembolsos pendientes. Se cancelan exclusivamente visitas PENDIENTES y órdenes PROGRAMADAS vinculadas a ellas; se mantiene el historial de atenciones realizadas. Un reembolso se confirma después por su propio flujo en Cobranza.

## Garantías

- Permiso ANULAR_VENTAS (administrador o delegado); usuario obtenido del token.
- Bloqueo de la venta compartido con cobros y devoluciones.
- Exige devolución de todas las cantidades y del total original, cubierta por notas 07 aceptadas/observadas y comprobante original válido.
- Cierre idempotente. No se vuelve a emitir una nota ni se repiten stock o reembolsos.
- Evento específico de cierre: no se reutiliza el evento de anulación que emite notas y devuelve dinero.
- Se registra fecha, usuario y motivo. Internamente se conserva el estado cerrado ANULADA, junto con DEVUELTA_TOTALMENTE para distinguir el motivo comercial y bloquear nuevas operaciones. El Kardex excluye el movimiento ficticio de anulación y conserva solo los reingresos reales de las notas.
- Reportes y Excel muestran «DEVUELTA TOTALMENTE» y distinguen un saldo compensado de un cobro.

## Instalación

Migración aditiva y reejecutable: scripts/prod/migracion_cierre_devolucion.sql. Agrega VENTAS.DEVUELTA_TOTALMENTE sin alterar importes ni documentos anteriores. La instalación desde el esquema incluye esta migración.

La venta de demostración #470 no se cierra automáticamente: el usuario debe confirmar el nuevo diálogo. Las verificaciones de cierre se ejecutan con H2 y datos ficticios.

Activación local: migración aplicada y backend reiniciado; health UP y Angular HTTP 200. Verificación de lectura: la venta #470 permanece REGISTRADA, DEVUELTA_TOTALMENTE=FALSE, con cuatro visitas pendientes; no se ejecutó su cierre. Validación: 18 pruebas del backend y 66 de Angular aprobadas; compilación Angular correcta.
