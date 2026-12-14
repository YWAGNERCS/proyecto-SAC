# Revisión de uso en celular — 14/12/2026

## Cambios

- Retorno visible y con destino explícito en páginas y formularios. Se conservan
  los retornos existentes para no mostrar dos controles de navegación.
- Tarjetas desplegables para Ventas, Cotizaciones, Cobranza, Productos, Compras,
  Clientes, Proveedores y Mantenimientos; tablas en escritorio.
- Importes y estados visibles, acciones secundarias en un menú, y ordenación
  accesible sin los encabezados de la tabla. Los permisos y cálculos pertenecen
  a cada pantalla, igual que en escritorio.
- Calendario mensual completo en celular: tocar un día muestra las visitas con
  sus nombres completos. Agenda semanal por días y técnico.
- Ventanas adaptadas a la altura disponible, controles táctiles, cierre con
  Escape, foco dentro del diálogo y retorno al control de origen.
- Aviso de cambios sin guardar en los trece destinos de formularios de clientes,
  proveedores, categorías, productos, cotizaciones, ventas, compras y órdenes.
  También protege recarga/cierre de pestaña y clientes/proveedores creados dentro
  de un formulario. El aviso se desactiva únicamente tras guardar correctamente;
  se conserva ante errores de guardado.

## Verificación

Compilación de producción y comprobación de CSP correctas. Pasaron las 240
pruebas de frontend. La revisión adicional de Chrome contra la API y Oracle
reales de desarrollo cubrió 21 pantallas en 320 y 390 píxeles: 42 combinaciones,
sin desbordamiento horizontal de la página ni excepciones JavaScript. Incluye
los formularios, las subpantallas de Configuración y cuentas por pagar.

Se comprobó que rechazar el aviso conserva el formulario y su texto, que aceptar
permite regresar al listado y que guardar no provoca una confirmación falsa.
También se añadió una línea de producto a una cotización sin guardarla, se
revisaron las cuotas persistidas y se seleccionó una visita de marzo de 2027
desde el calendario. Se probó una altura de 420 píxeles para comprobar el acceso
al campo y los botones con espacio de pantalla reducido.

Estas comprobaciones usan Chrome con emulación móvil y táctil. **No sustituyen
una prueba en un celular físico**: no había ninguno conectado a la laptop.
Las capturas son de la aplicación real; no son imágenes generadas.

## Operación que se conserva para revisión

En el entorno de desarrollo 4200, con autorización del propietario:

- Cliente ficticio 44; cotización **82**, convertida en venta **102**.
- Total S/ 3,295.50. Detracción de construcción del 4 %: S/ 132.00.
- Tres cuotas a JD de S/ 1,054.50. La primera vence el 15/12/2026 y se registró
  su pago ficticio anticipado el 14/12/2026. Las otras vencen el 14/01/2027 y
  14/02/2027. Pago a JD pendiente: S/ 2,109.00.
- Cuatro visitas pendientes vinculadas a la venta: 14/03, 14/06, 14/09 y
  14/12 de 2027.
- Pago ficticio 63 y constancia ficticia 64, con referencias explícitas de
  prueba. La constancia no se contabilizó como dinero recibido directamente por JD.
- La cotización se envió al correo de pruebas autorizado. Los dos recordatorios
  (antes y después de la constancia) registraron aceptación SMTP en su historial.
  La aceptación del servidor no acredita llegada a la bandeja de entrada.

La venta, sus movimientos y sus mantenimientos **no se eliminan**. No se emitió
comprobante ni se envió nada a SUNAT. El entorno de producción local 4300
permanece independiente: no recibe estos registros de prueba.

La identidad técnica temporal se usa únicamente durante la revisión y se elimina
al terminar; no se cambian contraseñas, factores ni sesiones personales. Los
datos exportados, correos, capturas y registros de la ejecución permanecen en
`C:/SGE-JD/tmp/prueba-movil-20261214` y `C:/SGE-JD/output/prueba-movil-20261214`;
no se versionan en GitHub.
