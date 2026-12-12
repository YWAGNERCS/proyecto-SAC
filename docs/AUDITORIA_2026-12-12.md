# Auditoría de SGE-JD · 12 de diciembre de 2026

**Actualización posterior:** se corrigieron A01 (dependencias Java) y A02
(restauración). Los resultados originales que siguen se conservan como evidencia;
el cierre y las comprobaciones están en
[Correcciones 1 y 4](CORRECCIONES_AUDITORIA_1_Y_4_2026-12-12.md).
Permanecen abiertos A03, A04, A05 y A06.

El sistema supera las pruebas ejecutadas, pero no está validado todavía como
instalación definitiva y limpia de 4300. Hay defectos de instalación y recuperación
que deben resolverse, además de dependencias Java con avisos de seguridad.

Se revisaron los dos repositorios en su estado de trabajo actual, la configuración
local, identidad, permisos, importación, facturación, cobranza, recordatorios,
respaldos y preparación de despliegue. No se cambiaron funciones durante esta
auditoría ni se enviaron mensajes o comprobantes reales. No se encendió 4300.

## Hallazgos

### A01 · Alta prioridad · Dependencias Java con avisos publicados

Se contrastaron 143 artefactos resueltos por Maven con OSV: 10 artefactos tienen
coincidencias de versión con 25 avisos únicos. El detalle está en
[el anexo de dependencias](AUDITORIA_2026-12-12_DEPENDENCIAS.json).
Las coincidencias no equivalen a 25 ataques demostrados ni convierten todas las
funciones del sistema en vulnerables. La explotación depende de las funciones
utilizadas, el origen de las entradas y la configuración.

Casos que requieren actualización:

| Componente resuelto | Versión | Evidencia y acción |
|---|---|---|
| Apache POI OOXML | 5.2.5 | CVE-2025-31672; el sistema sí abre XLSX subidos. El aviso se corrige desde 5.4.0. Elegir una versión compatible actual y volver a probar importaciones. |
| Commons Compress | 1.25.0 | CVE-2024-25710 y CVE-2024-26308; parche desde 1.26.0. Son avisos para DUMP/Pack200; no se encontró uso directo de esos formatos en el código revisado. |
| Jackson Core / Databind | 3.1.4 y 2.21.4 | Avisos de disponibilidad y deserialización; actualizar ambas familias de manera compatible con Spring Boot y las dependencias transitivas. Para avisos revisados hay correcciones en 3.1.7 y 2.21.7; no asumir que esos mínimos cubren todos los avisos. |
| Tomcat embebido | 11.0.22 | Siete avisos de versión en el anexo; varios requieren DIGEST, FORM, rewrite o condiciones de HTTP/2. No se demostró que esas rutas sean alcanzables aquí. Actualizar con la plataforma y validar la configuración efectiva. |
| Spring Web / WebMVC | 7.0.8 | Avisos para EscapedErrors, fragmentos SSE y XsltView. No se encontraron usos de estas funciones en la aplicación REST revisada. |
| Log4j API | 2.25.4 | Aviso de serialización JSON de MapMessage; no equivale al antiguo Log4Shell. Revisar y actualizar dentro del conjunto compatible. |

Evidencia local: `pom.xml:93`, árbol Maven resuelto guardado en
`C:/SGE-JD/tmp/auditoria-java-dependencias.json`, lectores XLSX en
`catalogo/importacion/ImportacionCatalogoService.java:58` e
`importacion/ventas/LectorVentasAnteriores.java:42`.

No se ejecutaron cargas maliciosas que pudieran agotar memoria o interrumpir el
servicio. El límite de subida de 5 MB no sustituye la actualización del lector.

Fuentes: [POI](https://github.com/advisories/GHSA-gmg8-593g-7mv3),
[Jackson Core](https://github.com/advisories/GHSA-p6pp-m3f8-5c89),
[Commons Compress](https://github.com/advisories/GHSA-4265-ccf5-phj5).
El anexo enlaza cada uno de los demás avisos consultados.

### A02 · Alta · La restauración puede anunciar éxito aunque haya errores

En `scripts/restaurar_sgejd.ps1:51` se acepta `impdp` con código 5 y se muestra
«Restaurado» sin analizar el registro completo ni verificar objetos y datos.
Solo se muestran sus tres últimas líneas.

Oracle define el código 5 como trabajo terminado **con errores**, que no son
necesariamente avisos inocuos. Una restauración incompleta puede aparecer como
correcta. No se ejecutó una restauración sobre datos reales para comprobarlo.

Corrección: tratar el código 5 como resultado pendiente de revisión; identificar
errores tolerables explícitos y verificar tablas, restricciones, objetos válidos
y datos esperados antes de indicar éxito. Ensayar en una base independiente.
Fuente: [códigos oficiales de Data Pump](https://docs.oracle.com/en/database/oracle/oracle-database/23/sutil/oracle-database-utilities-guide.pdf).

### A03 · Alta · El respaldo automático no cubre toda la recuperación

`scripts/respaldar_sgejd.ps1` exporta únicamente el esquema JDREFRIGERACION de
Oracle. `scripts/respaldo_automatico.ps1` copia y verifica ese DMP; no respalda
Postgres de Keycloak, sus claves y factores, los certificados ni la configuración
privada necesaria para recuperar la instalación completa.

La tarea «SGE-JD respaldo diario» existe. El último estado registrado fue OK el
11/12/2026 a las 18:32, con segunda copia configurada. Esto es positivo, pero no
demuestra una recuperación completa de ventas **y** acceso al sistema.

Si se pierde la laptop o el almacenamiento, podría recuperarse el negocio y faltar
la identidad para entrar, los permisos o la configuración para emitir. Hace falta
un respaldo protegido de identidad y configuración, con restauración ensayada y
verificación. No publicar estos archivos ni incorporarlos al repositorio.

### A04 · Alta · La instalación nueva de 4300 deja permisos incompletos

La secuencia documentada crea primero el esquema y después los usuarios y roles
BD2. Las migraciones de tablas recientes conceden permisos solo si esos usuarios
o roles ya existen. En una instalación vacía, esas concesiones se omiten.

Ejemplos verificables por lectura:

- `scripts/prod/migracion_areas_producto.sql:37` concede por roles de la sesión o
  si JD_APP ya existe. El esquema inicial la ejecuta antes de crear JD_APP.
- `scripts/prod/esquema_jdrefrigeracion.sql` crea RECORDATORIOS_COBRANZA y concede
  acceso solo si JD_APP ya existe.
- `migracion_bd2/05_usuarios_roles.sql:47` enumera tablas del negocio, pero no
  incluye AREAS_PRODUCTO ni RECORDATORIOS_COBRANZA en las concesiones iniciales.

Resultado esperado de esa secuencia: el backend, que entra como JD_APP, carece
de acceso a esas tablas aunque existan. Algunas pantallas podrían fallar o la
validación de esquema impedir el arranque. Incluye el módulo de recordatorios
recién añadido: debe corregirse también su instalación desde cero.

Además, `docs/PRODUCCION_LOCAL.md:73` conserva un comando de creación como SYS con
CURRENT_SCHEMA, mientras algunas migraciones usan USER_TABLES/USER_TAB_COLUMNS.
Eso no equivale a conectarse como propietario. La guía de inicio limpio ya señala
esta diferencia, pero el procedimiento principal debe quedar coherente.

Corrección: consolidar las concesiones de todas las tablas vigentes después de
crear usuarios y roles, ejecutar los scripts con el propietario correcto y probar
la instalación completa con JD_APP. No resolverlo dando privilegios globales.

Este hallazgo se verificó estáticamente; no se inició ni alteró el Oracle de 4300.
No debe presentarse todavía 4300 como instalación nueva comprobada.

### A05 · Media · Falta limitar el destinatario de los tokens JWT

`application-prod.properties:26` configura emisor y JWK. `SecurityConfig.java:156`
usa ese decodificador, pero no se encontró una restricción de `aud` para la API
ni un validador equivalente en el código o propiedades versionados.

Se comprueban firma, emisor y roles. Aun así, un token válido del mismo realm con
rol de negocio, emitido para otra aplicación, no queda rechazado por destinatario.
No es acceso sin contraseña ni una falsificación de JWT demostrada.

Corrección: definir audiencia propia del backend, emitirla mediante el mapper de
Keycloak y exigirla al validar el token. Probar que se rechaza un token con emisor
correcto pero audiencia equivocada, conservando los flujos autorizados.
Fuente: [validación de audiencias en Spring Security](https://docs.spring.io/spring-security/reference/servlet/oauth2/resource-server/jwt.html).

### A06 · Media · Cambios importantes siguen solo en la laptop

Ambos repositorios tienen decenas de archivos modificados o nuevos sin confirmar.
Entre ellos hay seguridad, acceso por correo, cobranza y recordatorios. Por tanto,
el estado probado localmente no coincide necesariamente con lo guardado en GitHub.

Impacto: pérdida del trabajo ante una avería, dificultad para reproducir el
despliegue y para volver a una versión conocida. Las acciones de GitHub de un
commit anterior no validan estos cambios sin subir.

Corrección: revisar el conjunto final, confirmar en cada rama los archivos
correspondientes sin secretos, subirlos y verificar sus workflows. No se hizo push
durante la auditoría.

## Comprobaciones satisfactorias

| Comprobación | Resultado y límite |
|---|---|
| Backend completo sin Oracle real | 465 contabilizadas: 464 aprobadas, 1 omitida, 0 fallos y 0 errores; 70 clases actualizadas en esta ejecución. |
| Frontend | 215 pruebas aprobadas, 50 archivos. |
| Código por correo de Keycloak | 15 pruebas aprobadas, sin SMTP real. |
| Dependencias npm | 0 avisos conocidos informados por `npm audit`; no garantiza ausencia de vulnerabilidades. |
| Endpoints sin sesión | Ventas, Cobranza y Accesos respondieron 401; `/actuator/env` también rechazó acceso. Health respondió 200, como está previsto. |
| Registro público | Deshabilitado en el realm activo de desarrollo. |
| MFA local | Flujo obligatorio activo, protección contra intentos, tokens de 5 minutos; Lucy y Lisandro tienen celular y recuperación configurados. |
| Secretos en versión actual | No aparecieron `.env`, `.env.prod`, application-local.properties, certificados p12/pfx/jks ni bloques de clave privada en los archivos actuales versionados examinados. No se escaneó todo el historial Git. |
| XML de entrada | Los lectores revisados deshabilitan DTD y entidades externas; el validador SUNAT comprueba estructura y firma en el código y pruebas. |
| Flujo de negocio aislado | Pruebas de cotización, venta, cobro, mantenimiento, contado con constancia pendiente, devoluciones y permisos aprobadas. Integraciones externas simuladas. |
| Recordatorios | Se probaron estados independientes, ausencia de doble envío por repetición, confirmación manual de WhatsApp y permisos. |
| Nube preparada | Caddy bloquea las rutas administrativas de Keycloak y el realm master; el catálogo público está deshabilitado por defecto y el override retira puertos de las bases. No se probó un servidor público real. |

Los correos compartidos y el acceso local de pruebas no deben trasladarse tal cual
a la nube. El usuario decidió configurar correos individuales al llegar ese día.
Cerrar una sesión revoca su renovación; un JWT ya emitido puede seguir siendo
válido hasta su vencimiento de cinco minutos, según el diseño actual.

## Límites y pendientes de validación

4300 sigue apagado, con los contenedores anteriores detenidos; no se ha verificado
que su base esté vacía. No se ejecutó su reinicialización bloqueada anteriormente.
No se restauró un respaldo ni se hizo pentest de un servidor público, escaneo de
imágenes Docker o auditoría contable/tributaria. No se ejecutó emisión real de
SUNAT. La prueba contabilizada como omitida es `RecordatorioCorreoRealTest`, de
correo real. No se revisó visualmente cada pantalla con
las cuentas reales ni se usaron sus contraseñas o códigos del celular.

La evidencia de las pruebas y consultas quedó en `C:/SGE-JD/tmp/` con prefijo
`auditoria-20261212-`; el anexo persistente contiene solo datos públicos de paquetes
y avisos, sin correos, contraseñas, tokens ni información de clientes.

## Orden de corrección

1. Corregir instalación y permisos; ensayar 4300 en una base independiente.
2. Completar respaldo de identidad/configuración y verificación de restauración.
3. Actualizar la plataforma y dependencias afectadas; repetir las pruebas y el
   análisis de avisos con las versiones resultantes.
4. Incorporar audiencia JWT y su configuración correspondiente en Keycloak.
5. Guardar la versión revisada en GitHub y comprobar sus workflows.
6. Validar el arranque limpio, los correos reales, las copias y el flujo completo
   del entorno elegido antes de comenzar operaciones definitivas.
