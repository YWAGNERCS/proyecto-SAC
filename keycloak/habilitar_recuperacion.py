"""Configura recuperación y SMTP sin cambiar contraseñas ni enviar mensajes.

python keycloak/habilitar_recuperacion.py [--prod]
Correos opcionales: RECUPERACION_CORREO_LISANDRO / RECUPERACION_CORREO_LUCY
en .env (o .env.prod). No se publican secretos en la salida.
"""
import os
import pathlib
import re
import urllib.parse
from configurar_realm import pedir, secreto, REALM, PROD, ARCHIVO_ENV

RAIZ = pathlib.Path(__file__).resolve().parent.parent


def propiedades(archivo):
    resultado = {}
    if archivo.exists():
        for linea in archivo.read_text(encoding="utf-8-sig").splitlines():
            if linea.strip() and not linea.lstrip().startswith(("#", "!")):
                clave, separador, valor = linea.partition("=")
                if separador:
                    resultado[clave.strip()] = valor.strip()
    return resultado


def configuracion():
    entorno = propiedades(RAIZ / ARCHIVO_ENV)
    if not PROD:
        entorno.update(os.environ)
    app = propiedades(RAIZ / "src/main/resources/application.properties")
    if not PROD:
        app.update(propiedades(RAIZ / "src/main/resources/application-local.properties"))

    def valor(clave):
        texto = app.get(clave, "")
        return re.sub(r"\$\{([^}:]+)(?::([^}]*))?\}",
                      lambda m: entorno.get(m[1], m[2] or ""), texto)

    usuario = entorno.get("KC_SMTP_USER") or valor("spring.mail.username")
    password = entorno.get("KC_SMTP_PASSWORD") or valor("spring.mail.password")
    smtp = {
        "host": entorno.get("KC_SMTP_HOST") or valor("spring.mail.host"),
        "port": entorno.get("KC_SMTP_PORT") or valor("spring.mail.port"),
        "from": entorno.get("KC_SMTP_FROM") or usuario,
        "fromDisplayName": "SGE-JD | JD Refrigeración",
        "auth": "true", "user": usuario, "password": password,
        "starttls": "true", "ssl": "false",
    }
    if not all(smtp[k] for k in ("host", "port", "from", "user", "password")):
        raise SystemExit("Falta configurar SMTP: revise MAIL_USERNAME/MAIL_PASSWORD o KC_SMTP_* en el entorno local.")
    return smtp, entorno


def main():
    smtp, entorno = configuracion()
    estado, respuesta = pedir("POST", "/realms/master/protocol/openid-connect/token", datos={
        "grant_type": "password", "client_id": "admin-cli",
        "username": "admin", "password": secreto("KC_ADMIN_PASSWORD")}, form=True)
    if estado != 200:
        raise SystemExit("No se pudo autenticar al administrador.")
    token = respuesta["access_token"]
    ruta = f"/admin/realms/{REALM}"
    # Validar todos los destinatarios solicitados antes de modificar usuarios.
    cambios = []
    for nombre in ("lisandro", "lucy"):
        correo = entorno.get("RECUPERACION_CORREO_" + nombre.upper(), "").strip()
        if not correo:
            continue
        if not re.fullmatch(r"[^\s@]+@[^\s@]+\.[^\s@]+", correo) or correo.lower().endswith((".test", ".invalid")):
            raise SystemExit(f"El correo de recuperación de {nombre} no es una dirección real válida.")
        estado, usuarios = pedir("GET", ruta + "/users?" + urllib.parse.urlencode({"username": nombre, "exact": "true"}), token)
        if estado != 200 or len(usuarios) != 1:
            raise SystemExit(f"No se encontró la cuenta {nombre}.")
        cambios.append((usuarios[0], correo))
    if len({correo.lower() for _, correo in cambios}) != len(cambios):
        raise SystemExit("Use un correo distinto para cada cuenta.")
    estado, _ = pedir("PUT", ruta, token, {"resetPasswordAllowed": True, "smtpServer": smtp})
    if estado != 204:
        raise SystemExit(f"No se pudo configurar la recuperación (HTTP {estado}).")
    for usuario, correo in cambios:
        if usuario.get("email", "").lower() == correo.lower():
            continue
        estado, _ = pedir("PUT", ruta + "/users/" + usuario["id"], token,
                          {"email": correo, "emailVerified": False})
        if estado != 204:
            raise SystemExit(f"No se pudo actualizar el correo de {usuario['username']} (HTTP {estado}).")
    estado, realm = pedir("GET", ruta, token)
    if estado != 200 or not realm.get("resetPasswordAllowed") or realm.get("smtpServer", {}).get("host") != smtp["host"]:
        raise SystemExit("No se pudo verificar la configuración guardada.")
    print("Recuperación y SMTP configurados. No se modificaron contraseñas ni se enviaron mensajes.")
    for nombre in ("lisandro", "lucy"):
        estado, usuarios = pedir("GET", ruta + "/users?" + urllib.parse.urlencode({"username": nombre, "exact": "true"}), token)
        correo = usuarios[0].get("email", "") if estado == 200 and usuarios else ""
        pendiente = not correo or correo.lower().endswith((".test", ".invalid"))
        print(nombre + (": pendiente de correo real" if pendiente else ": correo de recuperación registrado"))


if __name__ == "__main__":
    main()
