# Catálogo de detracciones de SGE-JD

Revisión: 12 de diciembre de 2026. El catálogo es una referencia versionada; no se actualiza solo cuando cambia una norma.

## Qué puede usar Lucy o Lisandro

En una cotización o venta, el asistente mantiene primero los trabajos de JD. En **Otro trabajo contratado** pueden buscar y confirmar los servicios adicionales. No basta con escoger un porcentaje: el detalle debe contener el servicio realmente contratado.

En **Consultar todos los códigos y sus reglas**, disponible también en Configuración, pueden buscar por código o nombre y abrir la fuente de SUNAT. Hay 36 códigos de bienes, servicios y regímenes especiales. No se ofrecen códigos retirados como 006, 013, 015, 018, 029 o 033. El régimen separado de la Ley 30737 no forma parte de este catálogo.

## Alcance operativo

Se habilitan los once servicios del Anexo 3 para las operaciones gravadas que admite el emisor de SGE-JD:

| Código | Clasificación | Tasa legal de referencia |
|---|---|---|
| 012 | Intermediación laboral y tercerización | 12 % |
| 019 | Arrendamiento de bienes | 10 % |
| 020 | Mantenimiento y reparación de bienes muebles | 12 % |
| 021 | Movimiento de carga | 10 % |
| 022 | Otros servicios empresariales | 12 % |
| 024 | Comisión mercantil | 10 % |
| 025 | Fabricación por encargo | 10 % |
| 026 | Transporte de personas del Anexo 3 | 10 % |
| 030 | Contratos de construcción | 4 % |
| 037 | Demás servicios gravados con IGV | 12 % |
| 044 | Beneficio de minerales metálicos gravado con IGV | 12 % |

La configuración sigue permitiendo ajustar tasas por el administrador. La consulta identifica expresamente la **tasa legal de referencia** y no la sustituye por un valor configurado. Las cotizaciones conservan el porcentaje pactado y las ventas históricas no se recalculan.

Los once servicios usan el cálculo existente sobre el importe total con IGV cuando supera S/ 700, con conversión a soles y redondeo del depósito. Se mantienen las comprobaciones de cliente con RUC, detalle y trabajo declarado. Las exclusiones legales y la clasificación real del contrato requieren revisión por el responsable: el sistema no determina automáticamente la actividad económica por el nombre de un producto.

Los 25 códigos restantes son **solo consulta**: no se permite enviarlos como un servicio común por cambiar el código en una petición. No se han implementado sus formularios, cálculos, impuestos o XML especiales. En particular:

- 027 requiere las reglas de valor referencial, vehículos, rutas y emisión de transporte; su límite no es S/ 700.
- 028 tiene depósito según ejes y peajes; no un porcentaje general.
- 002 requiere IVAP.
- 035 y 036 requieren tratamiento exonerado, no IGV 18 %.
- Los bienes requieren comprobar subpartida y supuestos; no todos tienen el mismo mínimo.
- 034 y 045 están en el Anexo 1 desde abril de 2025; no usar tablas antiguas del Anexo 2. Revisar también las exclusiones de traslado de la R.S. 175-2025/SUNAT.
- 040 corresponde a inmuebles; no se habilita como equipo o servicio del catálogo.

La emisión XML y la importación de ventas aceptan los once códigos operativos. Las ventas importadas conservan sus importes originales; no se les recalculan tasas actuales.

## Fuentes

- [SUNAT: Anexos y definiciones](https://orientacion.sunat.gob.pe/apendices-del-sistema-de-detracciones).
- [SUNAT: condiciones y exclusiones](https://emprender.sunat.gob.pe/principales-impuestos/impuesto-general-las-ventas-igv/sistema-detracciones-igv).
- [R.S. 086-2025: minería y códigos 044/045](https://www.sunat.gob.pe/legislacion/superin/2025/000086-2025.pdf).
- [R.S. 175-2025: traslados excluidos](https://www.sunat.gob.pe/legislacion/superin/2025/000175-2025.pdf).
- [R.S. 130-2019: páprika y plomo](https://www.sunat.gob.pe/legislacion/superin/2019/130-2019.pdf).
- [SUNAT: transporte de bienes terrestre](https://orientacion.sunat.gob.pe/detracciones-en-el-transporte-de-bienes-por-via-terrestre).
- [SUNAT: transporte público de pasajeros](https://orientacion.sunat.gob.pe/detracciones-servicio-publico-de-transporte-de-pasajeros-via-terrestre).
- [R.S. 266-2004: IVAP](https://www.sunat.gob.pe/legislacion/superin/2004/266.htm).

Algunas páginas generales conservan tablas antiguas: para minería se contrastaron las modificaciones de 2025 y para plomo la reincorporación de 2019.

## Despliegue y comprobación

No se requiere cargar registros de negocio ni una migración de datos para consultar los códigos nuevos. Las nuevas tasas operativas tienen valor predeterminado en el enum y se persisten solo al guardarlas desde Configuración. Los campos existentes admiten los nombres de las seis clasificaciones añadidas. Actualizar backend y frontend juntos y recargar el navegador: una pantalla antigua que intente guardar solo cinco tasas se rechaza con una indicación de recargar.

El mismo código se compila para los entornos de prueba y 4300. Este cambio no inicia contenedores ni elimina o modifica datos del entorno 4300. Las migraciones pendientes de otros cambios siguen siendo necesarias antes de usar ese entorno.

Pruebas locales: catálogo completo y códigos no operativos; umbral exacto y superior, USD, compatibilidad de trabajos; generación PDF/XML firmada con los seis códigos nuevos; búsqueda sin tildes, selección conservada al filtrar y recuperación de fallo de carga. No se utilizan certificados reales ni se envían comprobantes a SUNAT.
