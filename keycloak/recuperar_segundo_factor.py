"""Recuperación administrativa cuando se pierde celular Y códigos.

Ejecutar solo tras comprobar personalmente la identidad del titular.
No cambia la contraseña, el rol ni los permisos. Cierra todas sus sesiones,
invalida factores anteriores y exige nueva inscripción al iniciar sesión.
"""
import argparse
from segundo_factor import Administracion, ACCIONES, FLUJO


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("--prod", action="store_true")
    p.add_argument("--usuario", required=True, choices=("lisandro", "lucy"))
    p.add_argument("--identidad-verificada", action="store_true", required=True)
    args = p.parse_args()
    admin = Administracion()
    if admin.api("GET").get("browserFlow") != FLUJO:
        raise SystemExit("Primero debe estar activo el flujo obligatorio de segundo factor.")
    u = admin.usuario(args.usuario)
    ruta = "/users/" + u["id"]
    admin.api("POST", ruta + "/logout")
    acciones = list(dict.fromkeys(u.get("requiredActions", []) + list(ACCIONES)))
    admin.api("PUT", ruta, {"requiredActions": acciones})
    for c in admin.api("GET", ruta + "/credentials"):
        if c["type"] in ("otp", "recovery-authn-codes"):
            admin.api("DELETE", ruta + "/credentials/" + c["id"])
    print("Recuperación preparada para", args.usuario + ". Vincule un nuevo celular y guarde nuevos códigos.")
    print("No se modificaron la contraseña ni los permisos. Tokens existentes pueden durar hasta 5 minutos.")


if __name__ == "__main__":
    main()
