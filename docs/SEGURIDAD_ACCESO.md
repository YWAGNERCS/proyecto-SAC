# Acceso de Lucy y Lisandro

Keycloak controla el acceso; SGE-JD verifica los permisos en el servidor, además
de ocultar las acciones no autorizadas en las pantallas.

## Segundo factor

```powershell
python keycloak/segundo_factor.py
python keycloak/probar_segundo_factor.py
python keycloak/segundo_factor.py --activar
python keycloak/segundo_factor.py --informe
```

Preparar no cambia el flujo asignado al realm. La prueba necesita `requests` y
crea un cliente y una cuenta efímeros: no usa contraseñas de Lucy/Lisandro ni
crea operaciones comerciales. Al terminar elimina ambos recursos. Verifica
inscripción, rechazo de código incorrecto, ingreso correcto, recuperación y
que quitar los factores no permita volver al acceso por contraseña sola.

Activar exige el segundo factor en el flujo de navegador y pide a las dos
cuentas vincular su celular en el próximo inicio de sesión. Cada titular debe:

1. Entrar con su contraseña.
2. Abrir Google Authenticator o Microsoft Authenticator y escanear el QR.
3. Escribir el código de seis dígitos que aparece en su celular.
4. Guardar los códigos de recuperación en un lugar privado y seguro.

SGE-JD no genera el código del titular ni conserva su QR en archivos del proyecto.
La prueba usa solamente un secreto efímero en memoria. No se envían SMS ni correos.
Los códigos de recuperación son de un solo uso y se solicitan en el orden mostrado.

En un acceso posterior se solicita contraseña y código. Si se perdió el celular,
usar «Probar otra manera» y el código de recuperación solicitado. Si se perdieron
ambos, el responsable técnico debe comprobar personalmente la identidad y ejecutar:

```powershell
python keycloak/recuperar_segundo_factor.py --usuario lucy --identidad-verificada
```

Esto cierra sesiones, invalida los factores anteriores y exige nueva inscripción.
No cambia contraseñas ni permisos. Los access tokens ya emitidos pueden seguir
vigentes hasta cinco minutos. No existe un botón público para quitar el segundo factor.
Para producción agregar `--prod`. Mantener la cuenta administrativa de Keycloak
separada, con su contraseña privada; no compartirla con los usuarios del negocio.

Se desactivan los clientes de contraseña directa/flujo implícito del realm de
negocio, incluido `sgejd-pruebas`. El cliente público SPA sigue con código de
autorización y PKCE S256. La cuenta de servicio del backend conserva su flujo
client_credentials. Los scripts antiguos de pruebas-seguridad que usaban la
contraseña directa dejan de funcionar intencionadamente tras activar 2FA.
Las sesiones abiertas no se expulsan durante la activación; el nuevo acceso exige 2FA.

## Cuentas, autenticadores y sesiones desde Configuración

En `Configuración → Cuentas, celulares y sesiones` (`/configuracion/accesos`),
solo ADMIN puede consultar las cuentas de trabajo, sus autenticadores registrados
y sus sesiones online. Se muestran nombre dado al autenticador, fecha, estado de
recuperación, IP, inicio y último acceso de la sesión, con horas de Perú.
Nunca se devuelven contraseñas, secretos OTP ni códigos de recuperación.

El cierre requiere confirmación en pantalla y verifica en el servidor que la
sesión pertenezca a la cuenta indicada. Se registra en el historial de cambios.
Si es la propia sesión, también se limpia el acceso del navegador actual.
Keycloak revoca la sesión y su renovación; un access token ya emitido puede
seguir siendo válido hasta cinco minutos. No se presenta como corte instantáneo.

Un QR copiado o sincronizado puede usarse desde varios celulares y seguir siendo
un único registro de autenticador. La pantalla no afirma contar equipos físicos,
ni inventa modelos de celular o ubicaciones a partir de la IP.

API solo ADMIN: `GET /api/v1/admin/accesos` y
`DELETE /api/v1/admin/accesos/usuarios/{usuarioId}/sesiones/{sesionId}`.
El backend sigue usando su cuenta de servicio, sin dar acceso administrativo
de Keycloak al navegador. La incorporación es para el entorno local de 4200;
4300 queda pendiente de actualización y no se modifica con esta tarea.

## Permisos revisados

Estado local revisado: Lisandro tiene ADMIN; Lucy tiene ASISTENTE y
PERM_DEVOLUCIONES. Se conserva ese permiso ya concedido.

| Operación | Lucy | Lisandro |
|---|---|---|
| Cotizaciones, ventas, compras, clientes, cobros y programación de visitas | Sí | Sí |
| Registrar devoluciones de dinero | Sí, permiso concedido | Sí |
| Administrar permisos y ver auditoría | No | Sí |
| Modificar cuentas de JD, tasas y topes de descuento | No | Sí |
| Anular ventas/cobros, eliminar registros, ajustar inventario | Solo con permiso delegado | Sí |
| Ver costos y rentabilidad, modificar catálogo | Solo con permiso delegado | Sí |

Las autorizaciones están en `SecurityConfig` y las reglas específicas de negocio.
No se delega la administración de permisos ni se permite a un administrador
editar sus propios permisos por el formulario. Conceder o retirar un permiso
puede tardar hasta cinco minutos en reflejarse en un access token ya emitido.

## Dominio y HTTPS: preparación, sin despliegue

Se añade `compose-nube.yml` sobre `compose-prod.yml`, con un único punto HTTPS
en Caddy. Oracle y Postgres no publican puertos. El backend tampoco. Keycloak
conserva únicamente su puerto de administración en loopback; nunca abrirlo al
exterior. `/identidad/admin` y el realm master se bloquean en el proxy público.
La administración remota requiere un túnel SSH al servidor.

Frontend, API e identidad comparten origen, por ejemplo
`https://sistema.sudominio.pe`, con identidad en `/identidad`. El ejemplo no es
un dominio adquirido ni un sitio publicado. Caddy obtiene HTTPS al desplegar
con DNS y puertos correctos. La configuración no instala todavía una puerta
de acceso Cloudflare ni una VPN: eso se elige antes de publicar.

Antes de desplegar: elegir dominio y servidor, revisar acceso privado, preparar
secretos, migrar la base y probar restauración y envío de correo. No basta
ejecutar Compose para declarar el entorno seguro y listo para uso real.

```powershell
# Frontend: compilar para el futuro origen HTTPS (no altera el entorno local).
npm run build:nube
# Backend: solo validar, sin arrancar servidores.
$env:PUBLIC_HOST = 'sistema.sudominio.pe'
docker compose -f compose-prod.yml -f compose-nube.yml --env-file .env.prod config --quiet
# En el futuro servidor, registrar las direcciones exactas del cliente SPA:
$env:SGEJD_PUBLIC_ORIGIN = 'https://sistema.sudominio.pe'
python keycloak/configurar_realm.py --prod
python keycloak/segundo_factor.py --prod --activar
```

`SGEJD_PUBLIC_ORIGIN` también se usa al operar los scripts de seguridad contra
ese futuro Keycloak con ruta `/identidad`. No se cambian los localhost actuales.
La subred Docker 172.30.92.0/24 debe estar libre en el servidor; es la única
subred autorizada a proporcionar cabeceras de proxy a Keycloak.

Referencia oficial: https://www.keycloak.org/docs/latest/server_admin/

## Comprobaciones realizadas el 11/12/2026

- Keycloak real: inscripción OTP, rechazo de código incorrecto, acceso correcto,
  recuperación sin celular y nueva inscripción obligatoria tras retirar factores.
  Recursos temporales eliminados al terminar; no se enrolaron celulares reales.
- Segundo factor activado en el entorno local; Lucy y Lisandro tienen pendiente
  CONFIGURE_TOTP y CONFIGURE_RECOVERY_AUTHN_CODES. No hay clientes habilitados con
  contraseña directa o flujo implícito en el realm de negocio.
- Suite backend sin Oracle: 453 contabilizadas, 452 aprobadas y una omitida.
  Después se añadió una comprobación de permisos: las cuatro pruebas HTTP,
  incluido el flujo cotización/venta/cobro/mantenimiento, pasaron. Son pruebas
  aisladas con SUNAT, correo e identidad externa simulados, sin emisión real.
- Frontend: 196 pruebas aprobadas. Compilaciones local y nube con CSP correctas.
- Compose de nube validado con un dominio ficticio y sin arrancar servicios.
  No se ha desplegado un servidor ni se ha comprobado HTTPS contra un dominio real.
