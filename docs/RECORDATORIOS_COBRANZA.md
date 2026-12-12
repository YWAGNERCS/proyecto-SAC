# Recordatorios por WhatsApp, correo o ambos

En Cobranza, «Recordar» abre la elección de canal aunque falte un teléfono.
Se consultan el saldo actual y el contacto del cliente; se pueden corregir el
destinatario y el texto solo para ese recordatorio. El correo permite editar
también el asunto. El contacto maestro del cliente no cambia.

La opción **Ambos** exige los dos contactos y permite revisar un mensaje para
cada canal. La confirmación envía el correo y prepara WhatsApp; no pulsa Enviar
en WhatsApp. Cada canal conserva su UUID y resultado independiente: consultar
o reintentar un canal pendiente no vuelve a enviar el canal ya registrado.
Un fallo o corte de red parcial no se presenta como éxito de ambos.

En cada venta de Cobranza se muestran los últimos recordatorios por canal, con
fecha, usuario y estado. «Ver historial» abre un panel lateral con los últimos
diez registros. El resumen se consulta por lotes de hasta 200 ventas, con una
consulta para obtener el último intento de cada canal, sin una petición por fila.

Antes de confirmar se muestra una revisión final con canal, destinatario,
asunto y mensaje. El texto diferencia dinero pendiente a JD y constancias
pendientes. Si solo falta una constancia, no solicita nuevamente el pago a JD.

- WhatsApp devuelve un enlace `wa.me` con el número y texto revisados. La persona
  abre WhatsApp y pulsa Enviar allí. El estado guardado es PREPARADO_WHATSAPP:
  el sistema no puede confirmar el envío ni la lectura del mensaje.
- Tras pulsar Enviar en WhatsApp, «Confirmar que lo envié» muestra una segunda
  confirmación explícita. Guarda WHATSAPP_CONFIRMADO, el usuario del token y la
  fecha de su declaración. No equivale a una verificación de entrega o lectura.
  Repetir la confirmación no modifica quién la registró ni su fecha original.
- Correo utiliza el SMTP ya configurado de SGE-JD y envía únicamente después
  de la confirmación. ACEPTADO_SMTP significa que el servidor aceptó el mensaje;
  no confirma su llegada a la bandeja del destinatario ni detecta rebotes posteriores.
- FALLIDO indica un fallo previo al envío, como configuración ausente. INCIERTO
  y ENVIANDO requieren consultar el resultado y comprobar el correo antes de
  preparar otro intento. No hay envíos programados ni reintentos automáticos.

Cada confirmación lleva un UUID que se conserva ante doble clic o repetición
de la petición. El intento se persiste antes de contactar con SMTP. Un UUID
guardado nunca vuelve a enviarse, incluso después de reiniciar el backend;
con datos distintos se rechaza. Para otro envío intencional se prepara una nueva
revisión. Los últimos diez resultados de cada venta se muestran en el diálogo.

Una huella del saldo, moneda, cliente y documento se comprueba antes de guardar
el intento. Si hubo un pago o cambió el pendiente desde la revisión, se pide
actualizar el mensaje. La confirmación requiere un usuario autenticado de negocio,
y su nombre se obtiene del token. La acción queda en el historial de cambios.

El correo del cliente usa una plantilla con el logo de JD incrustado, referencia
de venta o comprobante, vencimiento e importes destacados. El pago a JD y las
constancias pendientes se muestran por separado. Si solo falta la constancia,
el encabezado lo indica y aclara que el pago a JD ya está cubierto.
El texto revisado se conserva y se escapa como HTML: el editor no permite inyectar
etiquetas. La plantilla utiliza los mismos importes validados al confirmar el
intento. No carga imágenes externas. Solo ofrece contacto por correo cuando hay
una dirección de empresa válida configurada. Este cambio no modifica WhatsApp.
Se valida un único correo real o un teléfono; las direcciones .test,
.invalid y .example no son destinatarios válidos para el envío.

En desarrollo, Hibernate crea RECORDATORIOS_COBRANZA al reiniciar. Para el futuro
4300, aplicar `scripts/prod/migracion_recordatorios_cobranza.sql` antes de iniciar
con validación del esquema y después `migracion_confirmacion_recordatorios.sql`.
El esquema de instalación nueva también incluye las columnas de confirmación.
Esta tarea no actualiza ni inicia 4300 y las pruebas no envían mensajes reales.
