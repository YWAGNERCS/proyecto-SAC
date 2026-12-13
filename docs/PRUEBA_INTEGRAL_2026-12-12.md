# Prueba interna de cotización, venta, cobro, mantenimiento y cierre

Realizada el 12/12/2026 contra la API y Oracle reales de desarrollo. Los importes,
el pago y la constancia son ficticios, autorizados para comprobar el sistema.
No representan dinero recibido ni un depósito tributario real.

## Registro que se conserva en desarrollo

- Cotización **81**, aceptada y convertida en venta **101** para un cliente del
  catálogo de prueba. El alcance indica instalación integral y cuatro visitas
  preventivas incluidas, sin cobrarlas de nuevo.
- Base S/ 2,792.80, IGV S/ 502.70, total **S/ 3,295.50**.
- Detracción del 4 %: **S/ 132.00**. Neto a JD: **S/ 3,163.50**.
- Tres cuotas de S/ 1,054.50. La primera tiene un pago ficticio registrado el
  12/12/2026. Las otras dos vencen el 12/01/2027 y 12/02/2027.
- Cuatro mantenimientos vinculados directamente a la venta: 12/03, 12/06, 12/09
  y 12/12 de 2027. Permanecen pendientes.
- El material de prueba 8 descontó una unidad al convertir la venta, de 8 a 7.
- Se conserva una constancia ficticia con referencia
  `PRUEBA-INTEGRAL-NO-REAL-20261212`, expresamente identificada como prueba.

## Comprobaciones

Antes de registrar la constancia, Cobranza y el cierre mensual mostraron
S/ 1,054.50 recibidos directamente por JD, S/ 2,109.00 pendientes a JD y
S/ 132.00 de detracción por acreditar. Saldo total: S/ 2,241.00.

Después de registrar la constancia ficticia, lo recibido por JD siguió siendo
S/ 1,054.50. La constancia acreditada pasó a S/ 132.00 y el saldo total bajó a
S/ 2,109.00, correspondiente solo a las dos cuotas pendientes. La detracción no
se contó como dinero directo de JD ni se utilizó para pagar una segunda cuota.

Los Excel exportados antes y después coinciden con los valores de la API en
la fila de la venta, sin celdas de error. Son reportes del estado actual de
cobranza; no se marcó el mes como revisado ni se congelaron saldos de otras ventas.

El recordatorio por correo se revisó y capturó en un servidor SMTP de loopback:
no salió de la laptop. Incluye los saldos separados y el logo. La repetición del
mismo identificador no produjo un segundo correo. WhatsApp quedó preparado,
sin abrir el enlace ni marcar un envío que no ocurrió. Un recordatorio revisado
antes de acreditar la constancia fue rechazado al intentar usar su revisión vieja.

Una constancia sin número fue rechazada. La revisión previa de emisión muestra
el total original, el pago previo, la detracción y únicamente las dos cuotas
pendientes. **No se emitió comprobante ni se envió nada a SUNAT.**

No se modificaron las contraseñas o factores de Lucy y Lisandro en desarrollo.
La identidad técnica temporal de la prueba fue eliminada.

## 4300 independiente

Se comprobó la instalación nueva descrita en [4300 con datos nuevos](4300_INICIO_LIMPIO.md):
sin operaciones comerciales, con las dos cuentas iniciales y sin copiar sesiones
o celulares. La venta 101 permanece únicamente en desarrollo. Los volúmenes
anteriores de producción no se borraron.

Las correcciones de scripts se comprobaron sobre Oracle real usando
`scripts/tests/probar_instalacion_nueva.py`, con un esquema temporal propio que
se elimina al terminar. Incluye ejecución completa del esquema, repetición de
la migración de cuotas emitidas y protección de valores antiguos de control de stock.

Las evidencias locales están en `C:/SGE-JD/tmp/prueba-integral-20261212`.
No se suben a GitHub los datos de prueba exportados, mensajes, secretos ni registros
del servidor. Los servicios se apagan al finalizar; el siguiente arranque conserva
los datos del entorno elegido.
