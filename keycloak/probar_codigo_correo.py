"""Prueba HTTP real en realm efímero, con buzón SMTP en memoria (sin correos reales).

No imprime ni guarda códigos. Elimina realm y buzón incluso si falla.
"""
import base64
import hashlib
import json
import queue
import re
import secrets
import socketserver
import threading
import urllib.parse
from configurar_realm import pedir, KC
from segundo_factor import Administracion, FLUJO
from habilitar_codigo_correo import habilitar
from probar_segundo_factor import enviar, seguir
import requests


class Buzon(socketserver.StreamRequestHandler):
    def handle(self):
        self.wfile.write(b"220 Local test mailbox\r\n")
        while line := self.rfile.readline(8192):
            command = line.decode(errors="replace").strip().upper()
            if command.startswith(("EHLO", "HELO")):
                self.wfile.write(b"250-local-test\r\n250 8BITMIME\r\n")
            elif command == "DATA":
                self.wfile.write(b"354 End with dot\r\n")
                data = []
                while (part := self.rfile.readline(8192)) not in (b".\r\n", b""):
                    data.append(part)
                self.server.messages.put(b"".join(data))
                self.wfile.write(b"250 queued locally\r\n")
            elif command == "QUIT":
                self.wfile.write(b"221 bye\r\n")
                return
            else:
                self.wfile.write(b"250 OK\r\n")


def main():
    if ":48080" in KC or "--prod" in __import__("sys").argv:
        raise SystemExit("Prueba exclusiva de desarrollo.")
    admin = Administracion()
    name = "prueba-email-" + secrets.token_hex(6)
    password = secrets.token_urlsafe(24)
    mailbox = socketserver.ThreadingTCPServer(("0.0.0.0", 0), Buzon)
    mailbox.daemon_threads = True
    mailbox.messages = queue.Queue()
    threading.Thread(target=mailbox.serve_forever, daemon=True).start()
    created = False
    try:
        status, _ = pedir("POST", "/admin/realms", admin.token, {
            "realm": name, "enabled": True, "loginTheme": "sgejd", "internationalizationEnabled": True,
            "supportedLocales": ["es"], "defaultLocale": "es", "bruteForceProtected": True,
            "smtpServer": {"host": "host.docker.internal", "port": str(mailbox.server_address[1]),
                           "from": "test@example.org", "auth": "false", "ssl": "false", "starttls": "false"}})
        assert status == 201, "No se pudo crear realm aislado."
        created = True
        admin.raiz = "/admin/realms/" + name
        flow = admin.preparar()
        admin.api("PUT", "", {"browserFlow": FLUJO})
        habilitar(admin)
        admin.api("POST", "/clients", {"clientId": name, "enabled": True, "publicClient": True,
                  "protocol": "openid-connect", "standardFlowEnabled": True,
                  "directAccessGrantsEnabled": False, "implicitFlowEnabled": False,
                  "redirectUris": ["http://127.0.0.1:9/callback"],
                  "authenticationFlowBindingOverrides": {"browser": flow},
                  "attributes": {"pkce.code.challenge.method": "S256"}})
        admin.api("POST", "/users", {"username": name, "enabled": True, "email": "person@example.org",
                  "firstName": "Prueba", "lastName": "Temporal", "emailVerified": False,
                  "credentials": [{"type": "password", "value": password, "temporary": False},
                   {"type": "otp", "userLabel": "Celular temporal",
                    "credentialData": json.dumps({"subType": "totp", "digits": 6, "counter": 0,
                                                   "period": 30, "algorithm": "HmacSHA1"}),
                    "secretData": json.dumps({"value": secrets.token_hex(10)})}]})
        uid = admin.usuario(name)["id"]
        email_execution = next(e["id"] for e in admin.ejecuciones() if e.get("providerId") == "sgejd-email-otp")

        def start():
            browser = requests.Session()
            challenge = base64.urlsafe_b64encode(hashlib.sha256(secrets.token_urlsafe(48).encode()).digest()).decode().rstrip("=")
            params = {"client_id": name, "response_type": "code", "scope": "openid",
                      "redirect_uri": "http://127.0.0.1:9/callback", "state": secrets.token_urlsafe(16),
                      "code_challenge": challenge, "code_challenge_method": "S256"}
            page = seguir(browser, browser.get(KC.replace("127.0.0.1", "localhost") + "/realms/" + name
                          + "/protocol/openid-connect/auth", params=params, allow_redirects=False, timeout=15))
            page = enviar(browser, page, {"username": name, "password": password})
            assert not page.is_redirect, "Contraseña sola no debe permitir acceso."
            if 'id="sgejd-email-code"' not in page.text:
                if 'id="kc-select-try-another-way-form"' not in page.text:
                    print("Diagnóstico seguro:", page.status_code,
                          re.findall(r'<input[^>]+name="([^"]+)"', page.text),
                          re.findall(r'<h[12][^>]*>(.*?)</h[12]>', page.text, re.S),
                          re.findall(r'<span[^>]*class="[^"]*kc-feedback-text[^"]*"[^>]*>(.*?)</span>', page.text, re.S))
                assert 'id="kc-select-try-another-way-form"' in page.text, "Falta opción de otro método."
                page = enviar(browser, page, {"tryAnotherWay": "on"}, "kc-select-try-another-way-form")
                assert "Código por correo" in page.text, "El nombre del método no se ve correctamente."
                assert "sgejd-email-otp-help-text" not in page.text, "Falta traducir la descripción."
                assert email_execution in page.text, "El selector no ofrece correo."
                page = enviar(browser, page, {"authenticationExecution": email_execution})
            assert 'id="sgejd-email-code"' in page.text, "No apareció formulario por correo."
            assert 'id="kc-select-try-another-way-form"' in page.text, "No permite volver al método del celular."
            return browser, page

        browser, page = start()
        assert mailbox.messages.empty(), "Abrir la opción no debe enviar correo."
        page = enviar(browser, page, {"operation": "send"}, "sgejd-email-code")
        assert 'name="emailCode"' in page.text, "No apareció campo del código."
        from email import policy
        from email.parser import BytesParser
        message = BytesParser(policy=policy.default).parsebytes(mailbox.messages.get(timeout=20))
        plain = message.get_body(preferencelist=("plain",)).get_content()
        code = re.search(r"\b([0-9]{6})\b", plain)[1]
        assert "5 minutos" in plain
        page = enviar(browser, page, {"operation": "send"}, "sgejd-email-code")
        assert "Espera un minuto" in page.text and mailbox.messages.empty(), "Reenvío sin límite."
        page = enviar(browser, page, {"operation": "verify", "emailCode": "wrong"}, "sgejd-email-code")
        assert not page.is_redirect and "no es correcto" in page.text, "Código incorrecto aceptado."
        assert not admin.usuario(name).get("emailVerified"), "Correo se verificó sin código válido."
        page = enviar(browser, page, {"operation": "verify", "emailCode": code}, "sgejd-email-code")
        assert page.is_redirect and "code=" in page.headers.get("Location", ""), "Código correcto no permitió acceso."
        assert admin.usuario(name).get("emailVerified"), "No se confirmó la propiedad del correo."
        print("OK: contraseña sola bloqueada; selector celular/correo; envío SMTP local; reenvío limitado; código incorrecto rechazado; código válido permite acceso.")
        browser, page = start()
        # Previous code cannot be used in another login session, even by same user.
        page = enviar(browser, page, {"operation": "verify", "emailCode": code}, "sgejd-email-code")
        assert not page.is_redirect, "Código de otra sesión aceptado."
        print("OK: código anterior no sirve en otra sesión; datos reales intactos.")
    finally:
        if created:
            fresh = Administracion()
            status, _ = pedir("DELETE", "/admin/realms/" + name, fresh.token)
            assert status == 204, "No se pudo eliminar realm temporal."
        mailbox.shutdown()
        mailbox.server_close()
        print("Realm y buzón temporales eliminados. No se enviaron correos reales.")


if __name__ == "__main__":
    main()
