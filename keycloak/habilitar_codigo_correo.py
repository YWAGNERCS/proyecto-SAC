"""Activa la alternativa de correo en desarrollo sin borrar celulares ni sesiones.

Requiere el proveedor sgejd-email-otp ya instalado. Nunca envía correos.
Con --prod aplica al Keycloak separado de 4300. No envía correos.
"""
import sys
import urllib.parse
from segundo_factor import Administracion, FLUJO


def habilitar(admin):
    if admin.api("GET").get("browserFlow") != FLUJO:
        raise RuntimeError("Active y pruebe primero el segundo factor obligatorio.")
    # Validate installed SPI and full MFA tree before mutating anything.
    proveedores = admin.api("GET", "/authentication/authenticator-providers")
    if not {"sgejd-email-otp", "sgejd-email-available"}.issubset({p["id"] for p in proveedores}):
        raise RuntimeError("Falta instalar la extensión de código por correo.")
    admin.preparar()
    ejecuciones = admin.ejecuciones()
    celular = next(e for e in ejecuciones if e.get("displayName") == FLUJO + " celular")
    padre = next(e for e in reversed(ejecuciones[:ejecuciones.index(celular)])
                 if e.get("authenticationFlow") and e["level"] == celular["level"] - 1)
    if padre["requirement"] != "REQUIRED" or celular["requirement"] != "ALTERNATIVE":
        raise RuntimeError("El segundo factor debe seguir siendo obligatorio.")
    # Email becomes an authentication factor. Only administrators may change
    # the mailbox; otherwise an already-open account could replace the factor.
    perfil = admin.api("GET", "/users/profile")
    email = next(a for a in perfil["attributes"] if a["name"] == "email")
    email.setdefault("permissions", {})["edit"] = ["admin"]
    # The owner may defer real mailboxes until cloud onboarding. Absence of
    # email must not strand a new account in an uneditable profile action.
    email.pop("required", None)
    admin.api("PUT", "/users/profile", perfil)
    # The conditional branch also excludes unavailable email from the method
    # selector. A bare alternative steals OTP enrollment for users without mail.
    rama = FLUJO + " correo"
    condicional = rama + " disponible"
    def alias_path(alias):
        return "/authentication/flows/" + urllib.parse.quote(alias, safe="")
    def flujo(parent_alias, alias):
        if not any(e.get("displayName") == alias for e in admin.ejecuciones()):
            admin.api("POST", alias_path(parent_alias) + "/executions/flow",
                      {"alias": alias, "type": "basic-flow", "provider": "basic-flow"})
    parent_alias = admin.api("GET", "/authentication/flows/" + padre["flowId"])["alias"]
    flujo(parent_alias, rama)
    flujo(rama, condicional)
    existentes = admin.ejecuciones()
    for e in existentes:
        if e.get("providerId") == "sgejd-email-otp" and e["level"] == celular["level"]:
            admin.api("DELETE", "/authentication/executions/" + e["id"])
    for proveedor in ("sgejd-email-otp", "sgejd-email-available"):
        if not any(e.get("providerId") == proveedor for e in admin.ejecuciones()):
            admin.api("POST", alias_path(condicional) + "/executions/execution", {"provider": proveedor})
    for e in admin.ejecuciones():
        if e.get("displayName") == rama:
            e["requirement"] = "ALTERNATIVE"
        elif e.get("displayName") == condicional:
            e["requirement"] = "CONDITIONAL"
        elif e.get("providerId") in ("sgejd-email-otp", "sgejd-email-available"):
            e["requirement"] = "REQUIRED"
        else:
            continue
        admin.api("PUT", f"/authentication/flows/{FLUJO}/executions", e)
    admin.preparar()  # phone REQUIRED, recovery alternative, never password-only


if __name__ == "__main__":
    habilitar(Administracion())
    print("Código por correo habilitado en " + ("4300" if "--prod" in sys.argv else "4200")
          + ". Celulares y recuperación conservados. No se enviaron mensajes.")
