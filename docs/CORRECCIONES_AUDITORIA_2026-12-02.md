# Correcciones y comparación con la auditoría de SGE-JD

**Fecha:** 02/12/2026 · America/Lima. **Instancia:** http://localhost:4200. **Repositorios activos:** C:/SGE-JD/bomerp-backend y C:/SGE-JD/bomerp-frontend.

Se atendieron H01–H17, conservando los cambios locales anteriores y la auditoría original. La tabla compara cada hallazgo con su corrección y su comprobación. “Corregido” se refiere al alcance local auditado; no certifica otras instancias ni implica un despliegue remoto.

## Resultado comparado

| Comprobación | Auditoría inicial | Después |
|---|---|---|
| Hallazgos de la matriz | 17 abiertos | 17 corregidos y verificados localmente |
| Venta 758: ganancia | S/ 345 | S/ 300; ingreso 1.800 y costo 1.500 |
| Frontend | 115 aprobadas | 122 aprobadas, 29 archivos |
| Backend | 381 contabilizadas; 2 errores y 1 omitida | 386 contabilizadas; 385 aprobadas, 0 errores/fallos y 1 omitida |
| npm audit completo | 7 avisos | 0 |
| Build y CSP | Correctos con advertencia CSS | Correctos sin esa advertencia |
| Respaldo diario y restauración acreditada | No acreditados | Tarea a las 18:30, copia D:/Res, hash idéntico y 37 tablas restauradas sin diferencias de conteos |
| Datos comerciales persistentes | 70 ventas, 60 compras, 59 cobros, 5 productos | Mismos conteos; 15 comprobaciones agregadas de anomalías nuevamente en cero |

## Matriz H01–H17

| ID | Prioridad original | Antes | Después y verificación |
|---|---|---|---|

| H01 | Alta | Rentabilidad no descuenta las devoluciones parciales | **Corregido.** La rentabilidad descuenta bases devueltas y revierte costo solo de unidades reingresadas. La vista atribuye la devolución a la venta original, y explica esa política. Pruebas de rentabilidad y notas parciales aprobadas. En Oracle y en la pantalla de la venta 758: ingreso 1.800, costo 1.500, ganancia 300. El resumen del periodo pasó de 16.440 / 13.588 / 2.852 a 15.870 / 13.113 / 2.757 (ingreso / costo / ganancia). |
| H02 | Alta | La lectura del catálogo administrativo no exige rol de negocio y devuelve costos | **Corregido.** GET de productos, categorías y áreas exige ADMIN o ASISTENTE. Los campos de costo se omiten salvo ADMIN, VER_RENTABILIDAD o CATALOGO; editar catálogo incluye conocer los costos que se editan. La prueba HTTP usa el conversor real de roles: usuario ajeno recibe 403 en las tres rutas; ASISTENTE recibe detalle y lista sin costoBase, margenPorcentaje ni ultimoCostoCompra; con permiso de rentabilidad sí recibe los campos. No se alteraron usuarios reales. |
| H03 | Media | Dos pruebas Oracle fallan antes de comprobar la emisión pendiente | **Corregido.** La prueba de venta por emitir crea su propio cliente dentro de la transacción y asigna clienteId. Los dos casos Oracle antes fallidos pasan. Suite completa: 386 contabilizadas, 385 aprobadas, cero fallos y cero errores; una prueba opcional omitida. |
| H04 | Media | Siete dependencias de desarrollo tienen avisos de vulnerabilidad | **Corregido.** Herramientas Angular build/CLI actualizadas a 22.3.0 y Vitest a 5.1.2; dependencias transitivas y lockfile actualizados sin forzar resolución. El runtime Angular compatible se mantiene en 22.2.3. npm audit: siete avisos antes, cero después, incluyendo dependencias de desarrollo. Las 122 pruebas del frontend y la compilación con CSP pasan. |
| H05 | Media | El calendario pierde legibilidad con el tema oscuro | **Corregido.** Fondos, bordes y colores del calendario e indicadores usan variables de tema. Se corrigió también el contraste del día actual. Comprobación real: fondo de calendario e indicador rgb(27,33,48) y texto de valor rgb(243,244,246) en oscuro. Captura antes/después conservada. |
| H06 | Media | Hay controles de detalle sin nombre accesible | **Corregido.** El buscador y la cantidad de cada línea de venta tienen nombres accesibles únicos; cantidad y precio de compra tienen etiquetas explícitas. La misma revisión de DOM que detectó cuatro controles sin etiqueta ahora devuelve cero en Nueva venta y Nueva compra. |
| H07 | Media | El resumen del Kardex omite ajustes y llama ventas a todas las salidas | **Corregido.** Kardex muestra ajustes de entrada/salida, saldo final del periodo y stock actual por separado. Las etiquetas incluyen órdenes y notas parciales. Las fechas no se parten y las ocho tarjetas se organizan en cuatro columnas de escritorio. Prueba de componente verifica ajustes, saldo de periodo 8 frente a stock actual 20, y retirada de datos ante error. En el Kardex real 492: saldo final y stock actual 564, ambos ajustes cero. |
| H08 | Media | Inicio, Ventas y Cobranza muestran ceros mientras todavía consultan | **Corregido.** Inicio, Ventas y Cobranza muestran un estado de consulta mientras cargan; no publican ceros provisionales ni indicadores parciales como definitivos ante error. Dos pruebas con una respuesta pendiente verifican ausencia de indicadores antes del resultado, cero solo como resultado real y ausencia de resumen si falla la consulta. |
| H09 | Media | El Kardex reduce errores distintos al mismo mensaje genérico | **Corregido.** Los errores del Kardex distinguen conexión, sesión, permiso, recurso, filtros, conflicto y disponibilidad. Hay acción Reintentar; se retiran datos previos y se descartan respuestas superadas por otra consulta. Pruebas verifican mensajes 401/403/503/500, ausencia de SQL en el mensaje, error de permisos tras una consulta válida y rechazo de fechas invertidas sin resultado viejo. |
| H10 | Media | El calendario descarga el historial completo de mantenimientos | **Corregido.** El calendario consulta /mantenimientos/rango con las fechas de su cuadrícula y vuelve a consultar al cambiar de mes. El servidor valida hasta 63 días. El resumen usa COUNT en lugar de cargar entidades para contarlas. Dos pruebas verifican parámetros de rango, rechazo de rango invertido o excesivo y ausencia de carga de listas para el resumen. En la aplicación, diciembre muestra cero visitas del mes y enero muestra la visita del 01/01/2027. No es un benchmark de carga. |
| H11 | Media | No se encontró una tarea local de respaldo programado ni una restauración reciente verificada | **Corregido.** Tarea Windows SGE-JD respaldo diario a las 18:30, retención de 14 copias y segunda copia en D:/Res. Verifica SHA-256, escribe estado y devuelve fallo si no puede respaldar/copiar; tres reintentos cada diez minutos y sin instancias paralelas. Ejecución real terminada en código 0 y estado OK. Copia idéntica en D:/Res. Restauración aislada final: 37 tablas sin diferencias de conteos; mismas 367 restricciones habilitadas/validadas. Se retiraron los dos esquemas temporales bloqueados. C: y D: están en discos físicos distintos. |
| H12 | Media | El backend de desarrollo escucha en todas las interfaces | **Corregido.** El perfil de desarrollo enlaza el backend a 127.0.0.1. El servicio activo fue reiniciado con esa configuración. Puertos reales: backend 8080 en 127.0.0.1; Angular 4200 en ::1. La aplicación autenticada sigue funcionando. No se publicó el entorno dev ni se cambió la configuración de producción. |
| H13 | Baja | La fecha de los archivos exportados se calcula en UTC | **Corregido.** Los nombres de exportación usan una función de fecha comercial con zona America/Lima. Prueba de regresión aprobada para 20:00, 23:59:59 y 00:00 local. El nombre no salta al día siguiente por UTC. |
| H14 | Baja | Las flechas de cambio de mes siguen sin texto visible | **Corregido.** Mes anterior y Mes siguiente son textos visibles. El calendario explica su desplazamiento horizontal y permite enfocar la región con el teclado. Comprobado el cambio de mes en escritorio y a 390×844: ambos textos visibles y sin desborde de documento. Se restituyó el tamaño de pantalla normal. |
| H15 | Baja | El ID y la fecha aparecen pegados en Rentabilidad | **Corregido.** Se implementó la utilidad compartida d-block para separar ID y fecha en Rentabilidad. Las fechas del Kardex tienen presentación sin cortes. La captura nueva muestra #758 y 02/12/2026 en líneas separadas y fechas del Kardex completas. |
| H16 | Baja | El README informa un número de pruebas desactualizado | **Corregido.** README del frontend deja de anunciar un total fijo de 33 pruebas. README de ambos proyectos y CONTEXTO enlazan esta comparación fechada y explican que se trata de la copia local. Corte de validación documentado con 122 pruebas frontend y 386 backend contabilizadas, comandos, límites y evidencias. Los archivos de la auditoría original permanecen intactos. |
| H17 | Baja | El CSS del layout excede el presupuesto de advertencia | **Corregido.** Marca y avatares se trasladaron a estilos compartidos. Se conserva el presupuesto original del componente; no se aumentó para ocultar la advertencia. npm run build:prod final pasa sin la advertencia previa de 406 bytes y la verificación CSP pasa. |

## Comandos de validación

- Backend completo: `mvn test -q`. Resultado: cero errores/fallos; una omisión opcional.
- Frontend: `npm test -- --watch=false`. Resultado: 122 aprobadas.
- Compilación: `npm run build:prod`. Resultado: sin advertencia de presupuesto; CSP correcta.
- Dependencias: `npm audit --json`. Resultado: cero avisos al corte de la actualización.
- Revisión de aplicación en Chrome, con restauración de tema y tamaño de pantalla.
- Reejecución de las consultas SQL de integridad de la auditoría.
- Ejecución real de la tarea Windows, comparación SHA-256 y restauración en un esquema nuevo bloqueado/sin autenticación.

## Respaldo operativo

La tarea **SGE-JD respaldo diario** usa el contenedor local **SGE-JD** y corre diariamente a las **18:30**, con **14 respaldos diarios de retención** y **segunda copia en D:/Res**, la ruta indicada por el usuario. Windows inicia la tarea cuando la sesión necesaria está disponible; Docker Desktop y Oracle deben estar encendidos. Si falla, hay tres reintentos a intervalos de diez minutos. No se lanzan copias paralelas.

Estado y registro: `C:/SGE-JD/respaldos/respaldo_estado.json` y `respaldo_automatico.log`. La segunda copia se compara por hash antes de declarar OK. Un destino inaccesible o un Oracle apagado produce un resultado de fallo comprobable; no se presenta como respaldo exitoso.

La ejecución comprobada terminó en código 0. El respaldo final `sgejd_diario_dev_20261202_1731.dmp` coincide por SHA-256 con su copia en D:/Res. La restauración recuperó 37 tablas con los mismos conteos y las mismas restricciones: 274 CHECK/no nulo, 37 claves primarias, 51 claves foráneas y 5 únicas, todas habilitadas y validadas. Los esquemas temporales propios fueron eliminados después de verificar sus estados LOCKED/NONE y guardar la evidencia.

C: y D: corresponden a discos físicos distintos (0 y 1). Ambos siguen en la misma computadora: esta segunda copia protege frente al fallo de uno de esos discos, pero no sustituye una copia externa frente a pérdida de todo el equipo. Si se cambia al contenedor de producción, debe reconfigurarse explícitamente la tarea hacia esa base.

## Límites que se mantienen

- Se verificó la copia local. No se accedió ni desplegó en AWS, ni se activó emisión fiscal real, pagos o envíos externos.
- Las pruebas de seguridad HTTP usan tokens simulados con el conversor de roles real. No se modificaron usuarios ni permisos de Keycloak.
- El calendario ya consulta un rango acotado y usa conteos agregados. No se realizó una prueba de carga ni se garantiza un tiempo de respuesta para volúmenes no medidos.
- Las pruebas Oracle usan escenarios de prueba; pueden avanzar secuencias y generar trazas de auditoría, aunque los registros comerciales de prueba se reviertan o retiren. La comprobación final conserva los 70/60/59/5 registros comerciales auditados.
- Se mantiene una prueba opcional omitida en la suite del backend. Los resultados no equivalen a una certificación de seguridad o contabilidad.

## Evidencia y trazabilidad

La entrega completa está en `C:/SISTEMAS DE INFORMACION/output/correcciones-sgejd/`: `comparacion.json`, esta matriz, la versión HTML imprimible, resúmenes de pruebas, auditoría npm, capturas, puertos, estado de tarea, hashes, comparación de restauración e integridad final. Los parches `backend-antes.patch` y `frontend-antes.patch` conservan el estado de cambios locales anterior a esta corrección; no deben aplicarse indiscriminadamente sobre trabajo posterior.

La auditoría original se conserva en `C:/SISTEMAS DE INFORMACION/output/auditoria-sgejd/`. Sus capturas se muestran como evidencia histórica en la comparación, sin sobrescribirlas.
