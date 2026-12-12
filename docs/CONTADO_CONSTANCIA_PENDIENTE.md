# Contado con detracción pendiente

Contado declara recibido el neto que corresponde a JD. La parte de detracción
se aplica al saldo únicamente cuando se registra una constancia vigente en
Cobranza. Una constancia anulada deja de cubrir el saldo.

Ejemplo de la venta 61:

- Total: S/ 4,851.81.
- Neto declarado a JD: S/ 4,657.81.
- Detracción prevista: S/ 194.00.
- Antes de la constancia: acreditado S/ 0.00, pendiente S/ 194.00.
- Con constancia completa: pendiente S/ 0.00; el dinero de JD sigue en S/ 4,657.81.

El cálculo es compartido por detalle de venta, Cobranza, exportaciones y cierre
mensual. El resumen de pagos y el estado mostrado se derivan del saldo efectivo,
por lo que también reconoce ventas antiguas marcadas PAGADO al guardarlas al contado.
Las ventas nuevas con deducción se guardan PENDIENTES y pasan a PAGADO cuando
el neto declarado más las constancias cubren el importe exigible.

El neto declarado se suma solamente cuando no existe un movimiento directo
de dinero para esa venta, incluso si ese movimiento fue anulado. Esto evita
duplicar cobros históricos o volver a dar por recibido un pago corregido.
Las devoluciones reciben por evento el neto contado declarado, para no asumir
que una constancia pendiente fue pagada. No se crean cobros ni constancias
automáticos para completar el desglose.

En dólares, la constancia se aplica por el monto de deducción guardado en la
moneda de la venta, conservando el depósito en soles calculado originalmente.
Esta corrección no modifica tasas, clasificación, XML ni documentos emitidos.

La revisión previa dice «Contado (pago directo a JD; constancia aparte)» y el
detalle enlaza el pendiente a Cobranza. Se mantiene la confirmación explícita
para registrar la constancia real, con su referencia, fecha y monto.

No requiere cambios del esquema. Se aplica en 4200 al actualizar el backend y
el frontend; 4300 permanece pendiente de despliegue.
