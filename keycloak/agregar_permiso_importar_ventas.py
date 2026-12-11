"""Añade solo el rol de importación; no cambia usuarios ni asigna permisos.

Usa la misma configuración local/--prod y autenticación que configurar_realm.py.
"""
import pathlib
import runpy


def main():
    config = runpy.run_path(str(pathlib.Path(__file__).with_name("configurar_realm.py")))
    pedir = config["pedir"]
    _, token = pedir("POST", "/realms/master/protocol/openid-connect/token", datos={
        "grant_type": "password", "client_id": "admin-cli", "username": "admin",
        "password": config["secreto"]("KC_ADMIN_PASSWORD"),
    }, form=True)
    estado, _ = pedir("POST", f"/admin/realms/{config['REALM']}/roles", token["access_token"], {
        "name": "PERM_IMPORTAR_VENTAS", "description": "Importar ventas anteriores sin emitir ni mover stock",
    })
    if estado not in (201, 409):
        raise SystemExit("No se pudo crear el permiso de importación.")
    print("Permiso de importación disponible. No se asignó a ningún usuario.")


if __name__ == "__main__":
    main()
