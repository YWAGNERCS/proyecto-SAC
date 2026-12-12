"""Prueba real de Keycloak con usuario/cliente efímeros; nunca usa claves reales.

Requiere requests. Elimina los recursos creados incluso si falla una comprobación.
No registra secretos OTP, contraseñas, códigos de recuperación ni tokens.
"""
import base64
import hashlib
import hmac
import html.parser
import re
import secrets
import struct
import time
import urllib.parse
import requests
from configurar_realm import KC, REALM
from segundo_factor import Administracion, ACCIONES


class Pagina(html.parser.HTMLParser):
    def __init__(self, texto):
        super().__init__()
        self.forms = []
        self.actual = None
        self.feed(texto)

    def handle_starttag(self, tag, attrs):
        a = dict(attrs)
        if tag == "form":
            self.actual = {"action": a.get("action"), "id": a.get("id"), "fields": {}}
            self.forms.append(self.actual)
        if tag == "input" and self.actual is not None and a.get("name"):
            if a.get("type") in ("hidden", "submit"):
                self.actual["fields"][a["name"]] = a.get("value", "")

    def handle_endtag(self, tag):
        if tag == "form":
            self.actual = None


def codigo(clave):
    key = clave.encode("utf-8")  # totpSecret es la clave original; el QR usa su Base32.
    digest = hmac.new(key, struct.pack(">Q", int(time.time()) // 30), hashlib.sha1).digest()
    offset = digest[-1] & 15
    return str((struct.unpack(">I", digest[offset:offset+4])[0] & 0x7fffffff) % 1000000).zfill(6)


def enviar(session, pagina, campos, form_id=None):
    # Keycloak considera localhost un contexto seguro y marca sus cookies Secure.
    # requests no aplica la excepción localhost de los navegadores. Solo esta
    # prueba local adapta la cookie en memoria; no cambia el servidor.
    for cookie in session.cookies:
        if cookie.domain in ("localhost.local", "localhost", "127.0.0.1"):
            cookie.secure = False
    forms = Pagina(pagina.text).forms
    assert forms, "No apareció el formulario esperado."
    form = next(f for f in forms if f["id"] == form_id) if form_id else forms[0]
    datos = {**form["fields"], **campos}
    r = session.post(form["action"], data=datos, allow_redirects=False, timeout=15)
    return seguir(session, r)


def seguir(session, r):
    for _ in range(12):
        if not r.is_redirect:
            return r
        destino = urllib.parse.urljoin(r.url, r.headers["Location"])
        if destino.startswith("http://127.0.0.1:9/"):
            return r
        r = session.get(destino, allow_redirects=False, timeout=15)
    raise AssertionError("Demasiadas redirecciones en autenticación.")


def main():
    admin = Administracion()
    flow_id = admin.preparar()
    sufijo = secrets.token_hex(6)
    nombre = "prueba-2fa-" + sufijo
    password = secrets.token_urlsafe(24)
    uid = cid = None
    try:
        admin.api("POST", "/users", {"username": nombre, "enabled": True,
                  "firstName": "Prueba", "lastName": "Temporal", "email": nombre + "@example.invalid",
                  "requiredActions": list(ACCIONES),
                  "credentials": [{"type": "password", "value": password, "temporary": False}]})
        uid = admin.usuario(nombre)["id"]
        admin.api("POST", "/clients", {"clientId": nombre, "enabled": True,
                  "publicClient": True, "protocol": "openid-connect", "standardFlowEnabled": True,
                  "directAccessGrantsEnabled": False, "implicitFlowEnabled": False,
                  "redirectUris": ["http://127.0.0.1:9/callback"],
                  "authenticationFlowBindingOverrides": {"browser": flow_id},
                  "attributes": {"pkce.code.challenge.method": "S256"}})
        cid = admin.api("GET", "/clients?clientId=" + nombre)[0]["id"]
        def empezar():
            session = requests.Session()
            verifier = secrets.token_urlsafe(48)
            challenge = base64.urlsafe_b64encode(hashlib.sha256(verifier.encode()).digest()).decode().rstrip("=")
            params = {"client_id": nombre, "response_type": "code", "scope": "openid",
                      "redirect_uri": "http://127.0.0.1:9/callback", "state": secrets.token_urlsafe(16),
                      "code_challenge": challenge, "code_challenge_method": "S256"}
            r = seguir(session, session.get(KC.replace("127.0.0.1", "localhost") + f"/realms/{REALM}/protocol/openid-connect/auth",
                       params=params, allow_redirects=False, timeout=15))
            return session, enviar(session, r, {"username": nombre, "password": password})
        session, r = empezar()
        assert not r.is_redirect, "La contraseña sola no debe completar el acceso."
        secret = re.search(r'name="totpSecret"[^>]*value="([^"]+)"', r.text)
        if not secret:
            print("Diagnóstico formulario:", re.findall(r'<input[^>]+name="([^"]+)"', r.text),
                  re.findall(r'<h[12][^>]*>(.*?)</h[12]>', r.text, re.S),
                  re.findall(r'<(?:p|span)[^>]*(?:instruction|message|error)[^>]*>(.*?)</(?:p|span)>', r.text, re.S))
        assert secret, "No apareció la configuración obligatoria del celular."
        clave = secret[1]
        r = enviar(session, r, {"totp": codigo(clave), "userLabel": "Celular de prueba"})
        # Los códigos se leen solo en memoria para probar recuperación; nunca se guardan.
        listado = re.search(r'<ol[^>]+id="kc-recovery-codes-list"[^>]*>(.*?)</ol>', r.text, re.S)
        codes = re.findall(r'(?:[A-Za-z0-9]{4}-){2}[A-Za-z0-9]{4}', listado[1] if listado else "")
        if not codes:
            print("Recuperación, campos:", re.findall(r'<input[^>]+name="([^"]+)"', r.text),
                  "identificadores:", re.findall(r'id="([^"]*(?:recovery|code)[^"]*)"', r.text),
                  "títulos:", re.findall(r'<h[12][^>]*>(.*?)</h[12]>', r.text, re.S))
        assert codes, "No se ofrecieron códigos de recuperación tras vincular OTP."
        recovery = codes[0].replace("-", "")
        r = enviar(session, r, {"saved": "on"})
        assert r.is_redirect and "code=" in r.headers.get("Location", ""), "La configuración no terminó."
        print("OK: contraseña sola no da acceso; exige vincular celular y guardar recuperación.")
        session, r = empezar()
        assert 'name="otp"' in r.text, "No pidió el código después de la contraseña."
        r = enviar(session, r, {"otp": "no-valido"})
        assert not r.is_redirect and 'name="otp"' in r.text, "Aceptó un código incorrecto."
        # Esperar un nuevo intervalo para no reutilizar el código de inscripción.
        restante = 31 - int(time.time()) % 30
        time.sleep(restante)
        r = enviar(session, r, {"otp": codigo(clave)})
        assert r.is_redirect and "code=" in r.headers.get("Location", ""), "Rechazó el OTP correcto."
        print("OK: rechaza código incorrecto y permite OTP correcto.")
        session, r = empezar()
        link = re.search(r'<a[^>]+href="([^"]+)"[^>]*id="try-another-way"', r.text)
        if not link:
            link = re.search(r'<a[^>]+id="try-another-way"[^>]*href="([^"]+)"', r.text)
        # Algunas versiones presentan un formulario JS en lugar de un enlace.
        if link and not link[1].startswith("javascript:"):
            r = seguir(session, session.get(urllib.parse.urljoin(r.url, link[1].replace("&amp;", "&")), timeout=15, allow_redirects=False))
        else:
            r = enviar(session, r, {"tryAnotherWay": "on"}, "kc-select-try-another-way-form")
        r = enviar(session, r, {"authenticationExecution": next(e["id"] for e in admin.ejecuciones()
                   if e.get("providerId") == "auth-recovery-authn-code-form")})
        assert 'name="recoveryCodeInput"' in r.text, "No apareció el formulario de recuperación."
        r = enviar(session, r, {"recoveryCodeInput": recovery})
        if not r.is_redirect:
            print("Diagnóstico de recuperación:", re.findall(r'<(?:p|span)[^>]*(?:instruction|message|error)[^>]*>(.*?)</(?:p|span)>', r.text, re.S),
                  "campos:", re.findall(r'<input[^>]+name="([^"]+)"', r.text))
        assert r.is_redirect and "code=" in r.headers.get("Location", ""), "Falló el código de recuperación."
        print("OK: permite entrar con el código de recuperación sin celular.")
        for c in admin.api("GET", f"/users/{uid}/credentials"):
            if c["type"] in ("otp", "recovery-authn-codes"):
                admin.api("DELETE", f"/users/{uid}/credentials/{c['id']}")
        session, r = empezar()
        assert not r.is_redirect and 'name="totpSecret"' in r.text, "Quitar OTP permitió saltarse el segundo factor."
        print("OK: quitar los factores obliga a vincular de nuevo; no deja entrar solo con contraseña.")
    finally:
        if cid:
            admin.api("DELETE", "/clients/" + cid)
        if uid:
            admin.api("DELETE", "/users/" + uid)
        print("Cuenta y cliente temporales eliminados.")


if __name__ == "__main__":
    main()
