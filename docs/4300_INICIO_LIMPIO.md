# 4300 con datos nuevos

4300 es el entorno de producción local. El objetivo es empezar sin clientes,
productos, categorías, cotizaciones, ventas, cobros, comprobantes ni visitas.
Solo se mantienen la estructura, los parámetros necesarios y las cuentas
iniciales de Lucy y Lisandro, con sus roles. No se copian celulares, códigos de
recuperación ni sesiones de 4200.

## Preparación ya disponible

- `compose-prod.yml` admite nombres de volúmenes separados mediante
  `SGEJD_ORACLE_VOLUME`, `SGEJD_KEYCLOAK_VOLUME` y `SGEJD_KEYCLOAK_DB_VOLUME`.
  Los nombres originales siguen siendo el valor predeterminado para evitar
  mover instalaciones existentes solo por actualizar el código.
- `python scripts/prod/preparar_base_nueva.py` muestra la selección propuesta sin
  cambiar archivos ni servicios. `--aplicar` guarda solo esos tres nombres en
  `.env.prod`. No borra volúmenes ni copia secretos de desarrollo.
- Oracle, Postgres y datos de Keycloak nuevos se inicializan de manera
  independiente. Los volúmenes antiguos quedan guardados para poder volver.
- El proveedor de correo está incluido en Compose de producción; la activación
  de seguridad admite `--prod` y conserva el segundo factor obligatorio.
- Los usuarios nuevos de producción no llevan correos ficticios ni factores
  inscritos. Deben cambiar la contraseña inicial y registrar su propio celular
  y códigos de recuperación al entrar por primera vez.
- Los correos definitivos y SMTP se configurarán al preparar la nube, por decisión
  del usuario. Hasta entonces el correo no aparece como alternativa operativa;
  no se copian los correos compartidos de pruebas.

## Activación pendiente de aprobación

La revisión automática bloqueó la primera acción porque agrupaba el copiado de
secretos SMTP, el apagado de 4200 y el arranque de producción. No se ejecutó:
`.env.prod`, los volúmenes y los servicios de producción se conservaron.
La alternativa prevista no copia credenciales SMTP y mantiene los datos viejos.

Después de autorizar el cambio de entorno:

1. Detener 4200 para no mantener dos Oracle en la laptop.
2. Aplicar `preparar_base_nueva.py --aplicar`. Comprobar que los tres volúmenes
   elegidos todavía no contienen una instalación; si ya existen, no vaciarlos
   ni reinicializarlos automáticamente.
3. Compilar y probar `keycloak/email-otp/pom.xml`; iniciar Oracle, Postgres y
   Keycloak con `compose-prod.yml` y `.env.prod`.
4. Copiar **toda** la carpeta `scripts/prod` al contenedor para resolver los `@@`.
   Ejecutar `esquema_jdrefrigeracion.sql` conectado como **JDREFRIGERACION** en
   FREEPDB1, no como SYS con CURRENT_SCHEMA: algunas migraciones usan USER_TABLES.
   El esquema solo se ejecuta en una instalación vacía. El `exit` está al final,
   después de las columnas de importación y de recordatorios de cobranza.
5. Aplicar la migración BD2 y revisar los permisos de las tablas nuevas para
   JD_APP; ejecutar las migraciones incrementales necesarias antes del backend.
6. Crear la identidad con `configurar_realm.py --prod`, aplicar el tema, activar
   `segundo_factor.py --prod --activar` y `habilitar_codigo_correo.py --prod`.
   No ejecutar `recuperar_segundo_factor.py` contra las cuentas de 4200.
7. Construir backend y frontend actuales y servir el frontend en 4300.
8. Verificar arranque con `ddl-auto=validate`, contadores de negocio en cero,
   roles correctos, ausencia de OTP/recuperación/sesiones antiguas, y que guardar
   una venta no emita automáticamente un comprobante. No hacer una venta real
   ni enviar correo/SUNAT como prueba de instalación.

Una vez operativo, los nombres elegidos se conservan en `.env.prod`: los
siguientes arranques usan los mismos datos. Un arranque normal no debe borrar,
reiniciar contadores ni generar volúmenes nuevos cada vez.
