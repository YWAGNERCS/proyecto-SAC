# Revisión de referencias SUNAT (28/11/2026)

Se compararon los ejemplos públicos de Greenter y las herramientas de OpenUBL con la
implementación Java de SGE-JD. La comparación no constituye certificación de producción.

## Casos revisados

| Caso | Referencia | Aplicación en SGE-JD |
|---|---|---|
| Factura | [Greenter: factura.php](https://github.com/thegreenter/demo/blob/master/examples/factura.php) | XML UBL, firma, envío SOAP, conservación de XML y CDR. Las operaciones actuales de JD son gravadas; el ejemplo también contiene una línea exonerada, que no se incorporó como nueva regla del catálogo. |
| Detracción | [Greenter: factura-detraccion.php](https://github.com/thegreenter/demo/blob/master/examples/factura-detraccion.php) | Código del servicio, cuenta, porcentaje, medio e importe en PEN. Se conservan las clasificaciones y el redondeo de JD; las cifras y cuentas de ejemplo no son configuración. |
| Crédito | [Greenter: factura-credito.php](https://github.com/thegreenter/demo/blob/master/examples/factura-credito.php) | Importe neto y fecha de vencimiento en XML. SGE-JD declara una cuota; el ejemplo externo declara dos. El calendario de múltiples cuotas no se añadió a Cobranza ni se simuló mediante abonos. |
| Nota de crédito | [Greenter: nota-credito.php](https://github.com/thegreenter/demo/blob/master/examples/nota-credito.php) | Referencia a factura/boleta, moneda, receptor original, importes y firma. JD utiliza motivo 01 (anulación total); el ejemplo utiliza motivo 07 (devolución por ítem). No son intercambiables. |

## Librerías

[OpenUBL/XHandler Java](https://github.com/project-openubl/xhandler-java) reúne XBuilder y
XSender. SGE-JD ya usa XBuilder 5.0.2 para construir y firmar el XML y un transporte SOAP
propio. El README de la rama principal presenta una próxima API 6.0.0 y Java 25;
SGE-JD usa Java 21. No se sustituyeron las dependencias por instrucciones de una versión
distinta. Greenter está escrito en PHP y se utilizó como referencia, no como un segundo backend.

## Correcciones implementadas

- Corrección del motivo de anulación total de las notas de crédito de boletas: la
  plantilla de XBuilder 5.0.2 utilizaba el tipo del documento afectado (03) como motivo.
  Se establece 01 antes de firmar, conservando 03 en la referencia a la boleta.
  El motivo corresponde al [catálogo 09 de SUNAT](https://www.sunat.gob.pe/legislacion/superin/2020/anexo3-193-2020.pdf).
- Validación de la serie/correlativo de la CDR frente al documento enviado, normalizando
  ceros a la izquierda. Se comprueba también el RUC emisor cuando consta en ReceiverParty.
- Un XML ajeno, ambiguo, sin código legible o con referencia distinta no acredita aceptación.
- Los códigos deben ser numéricos completos: no se eliminan letras ni se truncan cifras.
- Una aceptación con cbc:Note se presenta como OBSERVADO conservando el mensaje original.
- Se respeta la codificación declarada del XML de la CDR y se conservan los bytes del ZIP.
- Lectura acotada del ZIP y bloqueo de DTD y recursos externos del XML.

La estructura ReferenceID/ResponseCode/Description y las notas de la CDR se contrastaron con
el [manual del programador de SUNAT](https://cpe.sunat.gob.pe/sites/default/files/inline-files/manual_programador%20%281%29.pdf),
apartado de constancias ApplicationResponse. La validación de identidad añadida no es una
verificación criptográfica de la firma de SUNAT.

## Validación

Pruebas locales de empaquetado y transporte SOAP contra un servidor efímero de loopback,
CDR UTF-8 e ISO-8859-1, respuestas observadas/rechazadas y documentos equivocados o
ambiguos. Se amplió la comprobación criptográfica de los XML ordinarios y de las notas
de crédito en soles/dólares, incluyendo referencia a factura y boleta.

No se emitieron comprobantes a SUNAT ni se enviaron correos en esta revisión. El sistema
local permanece apagado. La habilitación de producción, el desglose de la proforma,
las cuotas múltiples y las notas parciales son trabajos diferentes de estas correcciones.

Actualización: las devoluciones por ítem se implementaron después de esta comparación. Ver NOTAS_CREDITO_PARCIALES.md para el flujo, alcance y migración pendiente de Oracle.
