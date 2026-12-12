# Cuotas pendientes al emitir el comprobante

La revisión de emisión y la creación del comprobante calculan el crédito con
los pagos directos vigentes registrados hasta la fecha de emisión. Excluyen
constancias de detracción/retención, cobros anulados y pagos con fecha posterior.
La consulta se realiza mediante la fachada de Ventas; Facturación no accede a
repositorios internos de Cobranza.

Ejemplo: total S/ 944, detracción S/ 38 y tres cuotas a JD de S/ 302. Si ya se
pagaron S/ 302, el XML declara crédito S/ 604 y dos cuotas de S/ 302. Conserva
el importe total y el SPOT. Un abono parcial reduce primero la cuota más antigua.
Si el neto a JD ya está cubierto, se declara contado y no se crean cuotas cero;
esto no acredita automáticamente la detracción pendiente en Cobranza.

Al autorizar la emisión se guardan tipo de pago, importe pendiente, pago previo
y cuotas en el comprobante. XML, PDF y reintentos leen esa instantánea, incluso
si después se registran o anulan pagos. El cronograma comercial de la venta no
se modifica. Un reemplazo autorizado toma una instantánea nueva.

La huella de revisión incluye el pago previo y el saldo: si un cobro cambia
antes de confirmar, se exige revisar nuevamente. Confirmación y cobros usan
el mismo bloqueo de la venta. No se posponen automáticamente cuotas vencidas:
si una cuota aún pendiente vence antes de la emisión, se exige revisar el acuerdo.

El portal usa los pagos registrados hasta la fecha del XML al comprobar sus
cuotas y conserva las condiciones validadas. El sistema dispone de fechas de
pago, no de la hora efectiva del depósito: debe registrarse correctamente la
fecha y revisarse el caso si un pago y una emisión ocurrieron el mismo día.

Los documentos históricos sin instantánea mantienen su cronograma original;
no se reconstruye su deuda con cobros actuales ni se reescribe su XML guardado.
No se modifica la fecha de emisión ni se altera un comprobante aceptado.

## Instalación

En desarrollo, Hibernate actualiza el esquema al siguiente arranque. El sistema
permanece apagado durante esta corrección y las verificaciones usan H2, transportes
simulados y certificados exclusivos de prueba; no se envía nada a SUNAT o clientes.

En una base de producción existente, con respaldo y backend detenido, ejecutar
como propietario `scripts/prod/migracion_condiciones_pago_emision.sql` antes de
iniciar con validación del esquema. El esquema inicial también incluye la tabla.
La migración es repetible y no rellena ni modifica comprobantes históricos.
