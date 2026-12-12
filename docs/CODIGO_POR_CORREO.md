# Código de acceso por correo

En el inicio de sesión: escribe tu usuario y contraseña, pulsa
**Probar otra forma → Código por correo → Enviar código a mi correo**.
Escribe los seis dígitos del último correo y pulsa **Verificar y entrar**.
El celular y los códigos de recuperación siguen disponibles.

El correo va a la dirección de la cuenta de Keycloak, no al correo de un cliente
de ventas. Solo un administrador puede cambiar esa dirección. Se muestra
parcialmente oculta. Si aún no estaba verificada, se verifica únicamente al
introducir el código recibido correctamente. No se solicitan direcciones nuevas
en el formulario de acceso. Para pruebas Lucy conserva la misma dirección que
Lisandro por pedido del usuario; en producción deben usar direcciones personales.

## Controles

- El código se genera con `SecureRandom`, vence a los cinco minutos y solo sirve
  en el usuario, realm, sesión y pestaña que lo solicitaron.
- Se guarda un resumen SHA-256 ligado a un nonce aleatorio; no se guardan ni
  registran códigos legibles. El envío SMTP no registra cuerpos ni excepciones.
- El consumo es atómico mediante `SingleUseObjectProvider.remove` de Keycloak:
  dos peticiones simultáneas no pueden usar el mismo código.
- Un reenvío invalida el código anterior. Un envío por minuto y hasta cinco
  envíos por quince minutos, por usuario, incluso abriendo otras pestañas.
- Cinco fallos de validación bloquean esta alternativa durante cinco minutos;
  también se notifica el fallo al control de fuerza bruta de Keycloak.
- SMTP fallido invalida el código; no hay reenvío automático. Abrir el formulario
  no envía correo. Se exige pulsar el botón de envío.
- El código de correo nunca sustituye la contraseña. El segundo factor sigue
  siendo obligatorio. No se habilitan password grant ni clientes de prueba.
- Si falta un correo real o SMTP, una condición oculta toda la rama de correo.
  Así la inscripción inicial del celular sigue funcionando en cuentas nuevas.

El correo es una alternativa de acceso; quien controle ese buzón y conozca la
contraseña puede entrar. Proteger también el correo con su propia verificación.

## Instalar en desarrollo

```powershell
mvn -f keycloak/email-otp/pom.xml verify
docker compose up -d --no-deps --force-recreate keycloak
python keycloak/probar_codigo_correo.py
python keycloak/habilitar_codigo_correo.py
```

JDK 21 y API Keycloak **26.8.0**. El JAR se genera en `target` y no se versiona.
El arranque `scripts/iniciar_sgejd.ps1` también lo compila y prueba. El Compose
falla claramente si falta el JAR, evitando crear por accidente una carpeta en su
lugar. La integración continua compila y ejecuta las pruebas de la extensión.

La prueba HTTP crea un realm, usuario y cliente temporales con un buzón SMTP
local en memoria. No usa SMTP real ni envía mensajes a personas; elimina sus
recursos al terminar. Las pruebas unitarias cubren caducidad, uso único,
reenvíos, límite de fallos, otra pestaña, cambio de destinatario y fallo SMTP.

`compose-prod.yml` también monta el proveedor para 4300. La activación de ese
entorno usa `python keycloak/habilitar_codigo_correo.py --prod`, después de
`python keycloak/segundo_factor.py --prod --activar`.
Sin correo o SMTP registrados se oculta la alternativa y se conserva el acceso
por celular. El usuario decidió registrar los correos reales al pasar a nube;
no se copian direcciones, secretos ni dispositivos de 4200.
Ver [el inicio limpio de 4300](4300_INICIO_LIMPIO.md).

## Desactivar sin borrar factores

En la consola de Keycloak, realm `bomerp` → Authentication → flujo
`sgejd-segundo-factor`, poner la rama `sgejd-segundo-factor correo` en `DISABLED`.
Conservar el segundo factor padre en `REQUIRED` y las alternativas de celular y
recuperación. No retirar el JAR mientras una ejecución activa lo referencie.
