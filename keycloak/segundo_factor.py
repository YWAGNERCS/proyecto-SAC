"""Prepara 2FA sin contraseñas nuevas ni cambios de permisos.

Sin --activar solo prepara un flujo independiente para probarlo.
Con --activar lo asigna al realm y solicita OTP + recuperación a lisandro/lucy.
Usa .env, o .env.prod con --prod. Nunca imprime credenciales.
"""
import argparse
import urllib.parse
from configurar_realm import pedir, secreto, REALM

FLUJO = "sgejd-segundo-factor"
ACCIONES = ("CONFIGURE_TOTP", "CONFIGURE_RECOVERY_AUTHN_CODES")


class Administracion:
    def __init__(self):
        estado, respuesta = pedir("POST", "/realms/master/protocol/openid-connect/token", datos={
            "grant_type": "password", "client_id": "admin-cli", "username": "admin",
            "password": secreto("KC_ADMIN_PASSWORD")}, form=True)
        if estado != 200:
            raise RuntimeError("No se pudo autenticar al administrador de Keycloak.")
        self.token = respuesta["access_token"]
        self.raiz = f"/admin/realms/{REALM}"

    def api(self, metodo, ruta="", datos=None):
        estado, respuesta = pedir(metodo, self.raiz + ruta, self.token, datos)
        if estado not in (200, 201, 204):
            raise RuntimeError(f"Keycloak respondió HTTP {estado} en {metodo} {ruta.split('?')[0]}.")
        return respuesta

    def usuario(self, nombre):
        usuarios = self.api("GET", "/users?" + urllib.parse.urlencode({"username": nombre, "exact": "true"}))
        if len(usuarios) != 1 or not usuarios[0].get("enabled"):
            raise RuntimeError(f"No se encontró una cuenta habilitada: {nombre}.")
        return usuarios[0]

    def ejecuciones(self):
        return self.api("GET", f"/authentication/flows/{FLUJO}/executions")

    def preparar(self):
        if self.api("GET").get("browserFlow") == FLUJO:
            # Nunca reconstruir paso a paso un flujo que ya atiende usuarios.
            ejecuciones = self.ejecuciones()
            activos = [e for e in ejecuciones if e.get("providerId") == "auth-otp-form"
                       and e["requirement"] == "REQUIRED"]
            recuperacion = [e for e in ejecuciones if e.get("providerId") == "auth-recovery-authn-code-form"
                            and e["requirement"] == "ALTERNATIVE"]
            if len(activos) != 1 or len(recuperacion) != 1:
                raise RuntimeError("El flujo activo cambió: revisar en consola antes de modificarlo.")
            return next(f["id"] for f in self.api("GET", "/authentication/flows") if f["alias"] == FLUJO)
        acciones = {a["alias"]: a for a in self.api("GET", "/authentication/required-actions")}
        if any(a not in acciones for a in ACCIONES):
            raise RuntimeError("Esta versión de Keycloak no ofrece las acciones OTP y recuperación requeridas.")
        for alias in ACCIONES:
            accion = acciones[alias]
            accion["enabled"] = True
            if alias == "CONFIGURE_TOTP":
                accion.setdefault("config", {})["add-recovery-codes"] = "true"
            self.api("PUT", "/authentication/required-actions/" + alias, accion)
        flujos = self.api("GET", "/authentication/flows")
        if not any(f["alias"] == FLUJO for f in flujos):
            self.api("POST", "/authentication/flows/browser/copy", {"newName": FLUJO})
        ejecuciones = self.ejecuciones()
        otp = next(e for e in ejecuciones if e.get("providerId") == "auth-otp-form")
        posicion = ejecuciones.index(otp)
        padre = next(e for e in reversed(ejecuciones[:posicion])
                     if e.get("authenticationFlow") and e["level"] == otp["level"] - 1)
        hijos = []
        for e in ejecuciones[ejecuciones.index(padre) + 1:]:
            if e["level"] <= padre["level"]:
                break
            hijos.append(e)
        if not any(e.get("providerId") == "auth-recovery-authn-code-form" for e in hijos):
            raise RuntimeError("El flujo no incluye la alternativa de recuperación. No se activa.")
        # 2FA obligatorio: no depende de si el usuario ya tiene OTP. Quitar OTP
        # desde la cuenta no permite volver a entrar con solo contraseña.
        for e in [padre] + hijos:
            proveedor = e.get("providerId", "")
            e["requirement"] = ("REQUIRED" if e is padre else "ALTERNATIVE"
                                if proveedor in ("auth-otp-form", "auth-recovery-authn-code-form") else "DISABLED")
            self.api("PUT", f"/authentication/flows/{FLUJO}/executions", e)
        # OTP en una rama alternativa con ejecución REQUIRED: permite inscribir
        # el celular cuando todavía no existe, manteniendo recuperación alternativa.
        rama = FLUJO + " celular"
        if not any(e.get("displayName") == rama for e in ejecuciones):
            parent_alias = self.api("GET", "/authentication/flows/" + padre["flowId"])["alias"]
            self.api("POST", f"/authentication/flows/{urllib.parse.quote(parent_alias, safe='')}/executions/flow",
                     {"alias": rama, "type": "basic-flow", "provider": "basic-flow", "description": "Código del celular"})
            self.api("POST", f"/authentication/flows/{urllib.parse.quote(rama, safe='')}/executions/execution",
                     {"provider": "auth-otp-form"})
        ejecuciones = self.ejecuciones()
        rama_e = next(e for e in ejecuciones if e.get("displayName") == rama)
        rama_e["requirement"] = "ALTERNATIVE"
        self.api("PUT", f"/authentication/flows/{FLUJO}/executions", rama_e)
        for e in ejecuciones:
            if e.get("providerId") == "auth-otp-form":
                e["requirement"] = "REQUIRED" if e["level"] == rama_e["level"] + 1 else "DISABLED"
                self.api("PUT", f"/authentication/flows/{FLUJO}/executions", e)
        self.api("PUT", "", {"otpPolicyType": "totp", "otpPolicyAlgorithm": "HmacSHA1",
                              "otpPolicyDigits": 6, "otpPolicyPeriod": 30,
                              "otpPolicyLookAheadWindow": 1, "otpPolicyCodeReusable": False})
        return next(f["id"] for f in self.api("GET", "/authentication/flows") if f["alias"] == FLUJO)

    def activar(self):
        # Leer y validar antes de tocar cuentas; conservar permisos y acciones previas.
        usuarios = [self.usuario(n) for n in ("lisandro", "lucy")]
        for u in usuarios:
            credenciales = self.api("GET", f"/users/{u['id']}/credentials")
            tipos = {c["type"] for c in credenciales}
            acciones = list(u.get("requiredActions", []))
            for accion, tipo in zip(ACCIONES, ("otp", "recovery-authn-codes")):
                if tipo not in tipos and accion not in acciones:
                    acciones.append(accion)
            self.api("PUT", f"/users/{u['id']}", {"requiredActions": acciones})
        # Cerrar los atajos interactivos del realm; las cuentas de servicio
        # client_credentials del backend se conservan.
        flow_id = next(f["id"] for f in self.api("GET", "/authentication/flows") if f["alias"] == FLUJO)
        for c in self.api("GET", "/clients"):
            cambios = {}
            if c.get("directAccessGrantsEnabled"):
                cambios["directAccessGrantsEnabled"] = False
            if c.get("implicitFlowEnabled"):
                cambios["implicitFlowEnabled"] = False
            if c.get("clientId") == "sgejd-pruebas":
                cambios["enabled"] = False
            # Los clientes internos protegidos (realm-management) heredan el
            # flujo del realm y Keycloak rechaza su modificación. Solo corregir
            # overrides existentes y fijar el cliente propio de la SPA.
            if c.get("standardFlowEnabled") and (c.get("clientId") == "bomerp-frontend"
                    or c.get("authenticationFlowBindingOverrides", {}).get("browser")):
                cambios["authenticationFlowBindingOverrides"] = {
                    **c.get("authenticationFlowBindingOverrides", {}), "browser": flow_id}
            if cambios:
                c.update(cambios)
                self.api("PUT", f"/clients/{c['id']}", c)
        self.api("PUT", "", {"browserFlow": FLUJO, "adminEventsEnabled": True,
                              "adminEventsDetailsEnabled": False})
        if self.api("GET").get("browserFlow") != FLUJO:
            raise RuntimeError("No se pudo verificar el flujo activo.")

    def informe(self):
        realm = self.api("GET")
        print("Flujo de acceso:", realm.get("browserFlow"))
        for nombre in ("lisandro", "lucy"):
            u = self.usuario(nombre)
            roles = self.api("GET", f"/users/{u['id']}/role-mappings/realm/composite")
            credenciales = self.api("GET", f"/users/{u['id']}/credentials")
            print(nombre + ":", ", ".join(sorted(r["name"] for r in roles
                  if r["name"] in ("ADMIN", "ASISTENTE") or r["name"].startswith("PERM_"))))
            print("  Celular vinculado:", any(c["type"] == "otp" for c in credenciales),
                  "| Configuración pendiente:", ", ".join(u.get("requiredActions", [])) or "ninguna")
        atajos = [c["clientId"] for c in self.api("GET", "/clients")
                  if c.get("enabled") and (c.get("directAccessGrantsEnabled") or c.get("implicitFlowEnabled"))]
        print("Clientes habilitados con atajo de contraseña/implícito:", ", ".join(atajos) or "ninguno")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--prod", action="store_true")
    parser.add_argument("--activar", action="store_true")
    parser.add_argument("--informe", action="store_true")
    args = parser.parse_args()
    admin = Administracion()
    if not args.informe:
        admin.preparar()
        if args.activar:
            admin.activar()
        print("Segundo factor " + ("activado; vincule cada celular en el próximo inicio de sesión."
                                  if args.activar else "preparado; el acceso actual se conserva."))
    admin.informe()


if __name__ == "__main__":
    try:
        main()
    except RuntimeError as error:
        raise SystemExit(str(error)) from None
