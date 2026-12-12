# Keycloak · identidad de SGE-JD (S10b)

Keycloak emite los tokens (JWT RS256) que el backend valida. Corre aparte del backend, con su propio Postgres.

| Pieza | Valor (desarrollo) |
|---|---|
| Consola | http://localhost:38080 · usuario `admin`; contraseña en `../.env` (`KC_ADMIN_PASSWORD`) |
| Realm | `bomerp` (login en español) |
| Roles | `ADMIN` (Lisandro) · `ASISTENTE` (Lucy) |
| Cliente de la SPA | `bomerp-frontend`: público, solo *Standard flow* (Authorization Code) con **PKCE S256 obligatorio**; *Direct access grants* desactivado. Retorno: `http://localhost:4200/auth/callback` |
| Cliente de pruebas | `sgejd-pruebas`: solo para `pruebas-seguridad/*.ps1` (PowerShell no puede hacer el login con redirección). Usa contraseña directa: **no crearlo en producción** |
| Usuarios | `lisandro` · `lucy` — contraseñas en `../.env` (`SGEJD_CLAVE_LISANDRO`, `SGEJD_CLAVE_LUCY`); en producción, en `../.env.prod` |
| Permisos delegables | `PERM_ANULAR_VENTAS`, `PERM_ANULAR_COBROS`, `PERM_DEVOLUCIONES`, `PERM_CATALOGO`, `PERM_ELIMINAR`, `PERM_SERVICIOS`, `PERM_DESCUENTO_AMPLIADO`, `PERM_AJUSTAR_INVENTARIO`, `PERM_VER_RENTABILIDAD`, `PERM_VENTA_FECHA_PASADA`, `PERM_EDITAR_PRECIO`: los crea `configurar_realm.py` y Lisandro se los da a un asistente en Configuración › Usuarios y permisos. Los topes de descuento y los permisos mismos no se delegan |
| Access token | 5 minutos; ante un 401 la SPA lo renueva con el refresh token |
| Eventos | Activados (login, canje de código, refresco, logout): consola → *Events* |

## Levantarlo

```powershell
cd C:\SGE-JD\bomerp-backend
mvn -f keycloak/email-otp/pom.xml verify
docker compose up -d keycloak-db keycloak
```

Antes, copie `.env.example` como `.env` y ponga las contraseñas (no se versiona). La primera vez Keycloak importa `realm-bomerp.json` (realm, roles, clientes y usuarios, **sin contraseñas**); luego ejecute, también para crear el realm si no aparece:

```powershell
python keycloak/configurar_realm.py
```

El script pone la contraseña de `.env` solo al crear una cuenta nueva; conserva las contraseñas de cuentas existentes. Deja activas la protección contra fuerza bruta (tras 5 intentos fallidos, espera de 1 a 15 minutos) y la política de contraseñas (10 caracteres o más, distinta del usuario y del correo).

## Verificación con celular y recuperación

### Código por correo (solo desarrollo 4200)

Ver [la guía del código por correo](../docs/CODIGO_POR_CORREO.md).
La extensión se compila antes de arrancar Keycloak. `habilitar_codigo_correo.py`
añade una alternativa al segundo factor obligatorio; conserva los celulares y
códigos de recuperación. No cambia el entorno 4300 ni envía mensajes al instalar.

Ver [la guía de seguridad](../docs/SEGURIDAD_ACCESO.md). `segundo_factor.py`
prepara un flujo separado; `probar_segundo_factor.py` lo comprueba con recursos
temporales y `segundo_factor.py --activar` lo aplica al negocio. Tras activarlo,
los scripts antiguos de contraseña directa se deshabilitan. No reconfigura
permisos ni contraseñas. Lucy y Lisandro vinculan sus propios celulares al entrar.

## Probar

### Diseño del acceso

El tema `sgejd` está en `themes/sgejd/login` y se monta en los dos archivos Compose.
Hereda los formularios de `keycloak.v2` y personaliza el layout compartido, los
colores y los textos en español e inglés. Incluye acceso, errores y recuperación.
`template.ftl` parte de Keycloak **26.8.0**: comparar con el original al actualizar
Keycloak para incorporar posibles cambios del layout o sus scripts.

Para instalarlo en un entorno que ya tiene el realm (la importación inicial no
actualiza realms existentes):

```powershell
docker compose up -d keycloak-db keycloak
python keycloak/aplicar_tema.py
```

Este comando solo selecciona el tema. Para el entorno de producción local, usar
su archivo Compose con `.env.prod` y ejecutar `aplicar_tema.py --prod`.
No es necesario ejecutar `configurar_realm.py` para cambiar el diseño.

Para volver al diseño original, seleccionar `keycloak.v2` en Realm settings →
Themes → Login theme. Los usuarios y el flujo de autenticación se conservan.

## Pruebas de acceso

### Recuperación de contraseña

Configurar el SMTP de Keycloak y habilitar «¿Olvidaste tu contraseña?»:

```powershell
python keycloak/habilitar_recuperacion.py
```

Usa la configuración SMTP existente del backend (`application-local.properties`
en desarrollo o `MAIL_USERNAME`/`MAIL_PASSWORD` de `.env.prod` en producción).
Se puede elegir otro remitente con `KC_SMTP_HOST`, `KC_SMTP_PORT`, `KC_SMTP_USER`,
`KC_SMTP_PASSWORD` y `KC_SMTP_FROM`. Usa autenticación con STARTTLS.
Keycloak conserva su propia configuración SMTP; actualizar la del backend no
la sincroniza automáticamente: ejecutar este comando de nuevo tras un cambio.

Cada cuenta necesita un correo real individual. Configurar en el archivo de
entorno privado `RECUPERACION_CORREO_LISANDRO` y `RECUPERACION_CORREO_LUCY` y
ejecutar de nuevo. El script no cambia contraseñas ni envía correos. No marcar
direcciones nuevas como verificadas sin comprobarlas. El flujo de recuperación
envía un enlace al correo asociado y aplica la política de contraseñas del realm.
Para producción local, usar `--prod`.

```powershell
cd bomerp-backend\pruebas-seguridad
.\05_matriz.ps1     # 14 casos: 401 / 403 / 200 / 201 / 204
```

## Exportar de nuevo (si cambia la configuración)

```powershell
docker exec sge-jd-keycloak /opt/keycloak/bin/kc.sh export --file /tmp/realm-bomerp.json --realm bomerp --users same_file
docker cp sge-jd-keycloak:/tmp/realm-bomerp.json keycloak/realm-bomerp.json
```

> El archivo exportado incluye los hashes de las contraseñas: antes de versionarlo, deje `"credentials" : [ ]` en cada usuario (las contraseñas viven solo en `.env`).
