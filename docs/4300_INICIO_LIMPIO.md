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

## Instalación nueva comprobada el 12/12/2026

Con la autorización del usuario se activó la alternativa de volúmenes separados,
sin copiar secretos SMTP ni datos de 4200. La instalación anterior se conserva
en sus volúmenes originales. La selección nueva quedó guardada en `.env.prod`.

- Oracle usa `sge-jd-prod-inicial-20261212-oracle`.
- La identidad usa los volúmenes `sge-jd-prod-inicial-20261212-keycloak` y
  `sge-jd-prod-inicial-20261212-identidad`.
- El backend arranca como JD_APP con `ddl-auto=validate`, sin permisos DDL.
- Las API devolvieron cero clientes, productos, categorías, proformas, ventas,
  compras, órdenes, contratos, equipos, mantenimientos y cobros. El cierre mensual
  no contiene operaciones. Las cuatro áreas estándar son parámetros iniciales.
- Solo hay dos cuentas personales: Lisandro (ADMIN) y Lucy (ASISTENTE). Deben
  cambiar la contraseña inicial y configurar OTP y recuperación. Ninguna tiene
  celular, recuperación inscrita ni sesiones antiguas. No se copió un correo de prueba.
- No hay clientes de contraseña directa o flujo implícito habilitados. Las
  identidades técnicas temporales de la comprobación se eliminaron.
- 4300 respondió HTTP 200 con CSP y el backend reportó UP. No se crearon ventas
  ni se enviaron mensajes o comprobantes en este entorno.

El usuario pidió que los correos definitivos se configuren al preparar la nube:
el SMTP y esos correos siguen pendientes. Esto no es un despliegue público con HTTPS.

Durante la comprobación se corrigieron tres problemas de instalación: lectura
indebida de DBA_ROLES desde una migración del propietario, permisos que faltaban
para tablas nuevas y CONTROL_STOCK definido como NUMBER en lugar de BOOLEAN.
La conversión automática de esa columna solo se permite si no contiene valores;
con valores antiguos se detiene y exige una conversión revisada con respaldo.

El esquema inicial completo y las migraciones repetibles se verificaron en un
usuario Oracle temporal independiente, sin privilegios DBA. También se comprobó
que la conversión de stock rechace datos antiguos sin cambiarlos. El usuario
temporal se eliminó después de la prueba.

## Repetir la preparación en otra instalación vacía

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

Para comprobar los scripts sin usar tablas de negocio:

```powershell
python scripts/tests/probar_instalacion_nueva.py --contenedor sge-jd-oracle-prod
```

La prueba crea únicamente `SGEJD_VALIDACION_INSTALACION` después de verificar
que no existe, ejecuta allí el esquema y lo elimina al terminar. Si ya existe,
se detiene sin tocarlo. Los registros de la prueba quedan en
`target/verificacion-instalacion` y no contienen contraseñas.
