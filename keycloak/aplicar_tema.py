"""Activa solo el tema de acceso, sin reconfigurar usuarios ni credenciales.

Desde bomerp-backend: python keycloak/aplicar_tema.py [--prod]
Requiere el volumen del tema montado y Keycloak iniciado.
"""
from configurar_realm import pedir, secreto, REALM


def main():
    estado, respuesta = pedir("POST", "/realms/master/protocol/openid-connect/token", datos={
        "grant_type": "password", "client_id": "admin-cli",
        "username": "admin", "password": secreto("KC_ADMIN_PASSWORD")}, form=True)
    if estado != 200:
        raise SystemExit("No se pudo autenticar al administrador. Revise la configuración local.")
    token = respuesta["access_token"]
    estado, _ = pedir("PUT", f"/admin/realms/{REALM}", token, {"loginTheme": "sgejd"})
    if estado != 204:
        raise SystemExit(f"No se pudo activar el tema (HTTP {estado}).")
    estado, realm = pedir("GET", f"/admin/realms/{REALM}", token)
    if estado != 200 or realm.get("loginTheme") != "sgejd":
        raise SystemExit("No se pudo verificar el tema activo.")
    print("Tema sgejd activado y verificado.")


if __name__ == "__main__":
    main()
