# Devoluciones parciales por ítem

## Uso

Ventas → desplegar detalle → Devolución parcial. Se habilita para el comprobante vigente aceptado u observado, con el permiso de anular ventas. Seleccionar cantidades disponibles, motivo y, únicamente para productos físicamente recibidos, reingreso al stock. Los servicios no reingresan al inventario.

La nota usa motivo 07 del catálogo 09 de SUNAT (devolución por ítem). Se conserva el comprobante original; la copia de cada línea guarda descripción, unidad, cantidad y base con el descuento original. El PDF y XML incluyen solo lo devuelto. Las anulaciones totales existentes conservan el motivo 01.

Puede haber varias notas. Las cantidades e importes quedan reservados incluso si SUNAT rechaza una: el hecho comercial ya ocurrió y no debe registrarse otra devolución física para intentar corregir el envío. Revisar el rechazo antes de continuar; el reemplazo de notas rechazadas no forma parte de este flujo.

## Saldo y dinero

El total original se conserva. Cobranza descuenta el crédito acumulado de devoluciones y limita nuevos pagos al saldo vigente. Si los pagos previos superan el importe exigible, el exceso aparece como devolución pendiente. Registrar después el reembolso efectivo en Cobranza → Devoluciones. La nota no acredita por sí sola que JD devolvió dinero ni revierte depósitos o retenciones efectuados ante terceros.

Se bloquea la anulación total posterior para evitar duplicar stock y crédito; las cantidades restantes se devuelven mediante nuevas notas. El resto de la venta y sus mantenimientos no se cancelan automáticamente. La corrección de un cobro con devoluciones requiere revisar sus reembolsos, por lo que se impide anularlo desde el flujo ordinario.

Se registra el usuario y una clave de solicitud para evitar duplicados al reintentar desde el navegador. El bloqueo de la venta serializa devolución, cobro y anulación. El cierre mensual utiliza únicamente la base e IGV de cada nota, en el período de emisión y cuando tenga validez en producción.

## Instalación

Con Oracle y el backend detenidos no se aplicó ningún cambio de datos durante el desarrollo. Antes de iniciar la nueva versión, respaldar y ejecutar como propietario del esquema en el PDB de destino:

```sql
@migracion_notas_credito_parciales.sql
```

El archivo está en `scripts/prod`. Es reejecutable, conserva los datos históricos y convierte las notas anteriores en motivo 01. Permite varias notas y reembolsos por venta; conserva la unicidad de serie/número y añade clave de solicitud e índice de anulación total. Está preparado para la versión de Oracle del proyecto que admite BOOLEAN. El esquema de instalación incluye esta extensión.

No se enviaron comprobantes a SUNAT ni correos. La migración en Oracle y la validación real en BETA quedan pendientes para cuando se encienda el entorno.

Referencia: https://www.sunat.gob.pe/legislacion/superin/2021/anexo-165-2021.pdf

## Activación en Oracle

La migración scripts/prod/migracion_notas_credito_parciales.sql está preparada, pero NO se ejecutó: Oracle y la aplicación siguen apagados. Con respaldo y backend detenido, ejecutarla como propietario del esquema antes de usar la función. El esquema de instalación también la incluye. Las notas ya emitidas mantienen motivo 01; no se elimina información.

La nota se registra comercialmente al crearla y sigue la cola de SUNAT. Un rechazo no repone cantidades ni revierte automáticamente el saldo o stock: requiere revisar la respuesta y resolver la emisión, evitando duplicar la devolución. Los reembolsos se confirman por separado en Cobranza. Tras devoluciones parciales se bloquea anular otra vez el total y anular los cobros vinculados para no duplicar devoluciones.

Actualización del 28/11/2026: migración aplicada en desarrollo al encender el sistema. Respaldo Data Pump previo: C:/SGE-JD/respaldos/antes_nc_parciales_20261128.dmp. Oracle, Keycloak, backend y frontend respondieron. Esto no implica migración ni habilitación en producción.
