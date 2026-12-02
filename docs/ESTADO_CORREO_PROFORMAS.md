# Seguimiento del envío de proformas

La lista separa el estado comercial (por ejemplo, «Pendiente de respuesta») del correo al cliente. El indicador de correo es persistente: Por enviar, Enviado, Enviado sin PDF, No enviado: error, Último reenvío fallido o Sin correo del cliente. Enviando es un estado temporal exclusivo de la solicitud en curso.

Los nuevos intentos guardan resultado, fecha/hora de Lima y destinatario, independientemente del éxito. Un reenvío fallido conserva el indicador de un envío anterior. El botón pasa a Reenviar y solicita confirmación cuando ya hay un correo registrado. Descargar el PDF no marca un envío. Enviado significa envío registrado por el sistema, no lectura del cliente.

Los registros históricos con enviado_correo=true se muestran como Enviado; no se inventan fecha, destinatario ni detalle del adjunto. La proforma #222 conserva su envío anterior sin reenviarse.

Migración scripts/prod/migracion_estado_correo_proforma.sql aplicada únicamente en desarrollo local. Backend UP y compilación Angular correcta. Validación: 11 pruebas de backend y 74 de Angular aprobadas. No se enviaron correos reales durante la implementación.
