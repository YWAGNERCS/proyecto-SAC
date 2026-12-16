# Acceso privado desde el celular

Es una opción de desarrollo para el mismo Wi-Fi. Utiliza los datos de 4200; no inicia ni copia información a 4300. No configura el router, túneles ni publicación en Internet.

## Preparación en la laptop

1. Compile el frontend: `npx ng build --configuration lan`, dentro del repositorio frontend.
2. En el backend ejecute `python scripts/lan/preparar_lan.py --ip <IPv4-del-WiFi> --prefijo 24`. Usa Docker/OpenSSL y descarga Caddy del repositorio oficial verificando su suma publicada. La configuración, claves y certificados quedan en `.lan`, ignorado por Git y con permisos limitados al usuario, administradores y SYSTEM.
3. Active Keycloak: `docker compose -f docker-compose.yml -f .lan/keycloak.yml up -d keycloak-db keycloak`. Espere su arranque y ejecute `python scripts/lan/configurar_cliente.py`. Solo agrega el retorno, origen y salida exactos del cliente existente. Conserva usuarios y segundo factor.
4. Ejecute `scripts/lan/permitir_wifi.ps1` en PowerShell como administrador de Windows. Abre únicamente TCP 8443, para Caddy, la interfaz inalámbrica, la IP local y la subred configuradas. No desactiva el firewall. Para revocarlo: `Remove-NetFirewallRule -Name SGEJD-WiFi-HTTPS` como administrador.
5. Con el backend apagado, ejecute `powershell -NoProfile -File scripts/lan/iniciar_wifi.ps1`. Usa los perfiles `dev,lan`, facturación simulada y recordatorios programados desactivados para esta prueba. No use el inicio habitual mientras realiza esta prueba: ese inicio no aplica la configuración LAN de Keycloak. La laptop puede seguir usando 4200 si enciende además `npx ng serve --host 127.0.0.1` en el frontend.

El enlace exacto está en `.lan/acceso.json`. El proxy solo escucha en la IP privada configurada. Las bases, backend y administración de Keycloak continúan en loopback. El perfil LAN verifica firma, fechas y dos emisores exactos: localhost y la dirección HTTPS preparada; está excluido del perfil prod.

## Primera vez en Android

Copie **solo** `.lan/SGEJD-WiFi.crt` al teléfono (certificado público). Nunca copie los archivos `.key`. Instálelo como certificado de autoridad CA desde los ajustes de seguridad del teléfono; no como certificado de Wi-Fi empresarial. La ruta varía según Android/Samsung. [Ayuda de Google](https://support.google.com/pixelphone/answer/2844832?hl=es).

Conecte el teléfono al mismo Wi-Fi y abra el enlace HTTPS. Si el navegador todavía muestra un error de certificado, revise la instalación y la IP: no omita la advertencia. El acceso sigue requiriendo usuario, contraseña y segundo factor. La autoridad está limitada a la subred privada, dura 90 días y el certificado del servidor 30 días. Elimine la autoridad de prueba del teléfono cuando deje de utilizarla. No se instala automáticamente en Windows.

Después de editar el frontend hay que compilar nuevamente y repetir preparar_lan.py para actualizar los hashes CSP. Si cambia la IP, prepare de nuevo el certificado, retornos, firewall y backend; si cambia la subred, el script exige revisar la autoridad anterior en vez de reemplazarla silenciosamente.

## Apagado y nube

`scripts/detener_sgejd.bat` también detiene el proxy privado, conservando los datos. `detener_proxy.ps1` detiene únicamente Caddy.

La nube usa `compose-nube.yml`, un dominio HTTPS y su configuración de identidad independiente. No necesita este certificado ni el perfil LAN. El frontend LAN obtiene su dirección del navegador; la IP no se guarda en ventas o clientes. El entorno limpio 4300 conserva su base e identidad separadas: esta prueba no importa cuentas, códigos OTP ni registros de desarrollo.

## Verificación realizada

Compilación Angular LAN y nueve pruebas unitarias del validador correctas. Prueba real con TLS validado contra la autoridad explícita: SPA y ruta profunda accesibles; administración, realm master, .env y actuator bloqueados; API sin token rechazada; tokens firmados desde ambos emisores aceptados. La identidad técnica de prueba se elimina al terminar. Falta la instalación del certificado y la comprobación en el teléfono físico del usuario.
