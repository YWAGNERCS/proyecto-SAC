"""Agrega exclusivamente los retornos HTTPS de esta Wi-Fi al cliente existente."""
import importlib.util
import json
from pathlib import Path
import urllib.parse
import urllib.request

REPO = Path(__file__).resolve().parents[2]
spec = importlib.util.spec_from_file_location('kcconfig', REPO/'keycloak/configurar_realm.py')
config = importlib.util.module_from_spec(spec)
spec.loader.exec_module(config)

def configurar():
    origen = json.loads((REPO/'.lan/acceso.json').read_text())['origen']
    base = 'http://127.0.0.1:38080'
    def llamada(metodo, ruta, datos=None, token=None, formulario=False):
        headers = {}
        if token: headers['Authorization'] = 'Bearer '+token
        if datos is not None:
            headers['Content-Type'] = 'application/x-www-form-urlencoded' if formulario else 'application/json'
            datos = urllib.parse.urlencode(datos).encode() if formulario else json.dumps(datos).encode()
        with urllib.request.urlopen(urllib.request.Request(base+ruta, data=datos, headers=headers, method=metodo), timeout=30) as r:
            contenido = r.read()
            return json.loads(contenido) if contenido else None
    token = llamada('POST', '/realms/master/protocol/openid-connect/token', {
        'grant_type':'password','client_id':'admin-cli','username':'admin',
        'password':config.secreto('KC_ADMIN_PASSWORD')}, formulario=True)['access_token']
    ruta = '/admin/realms/bomerp/clients'
    cliente = llamada('GET', ruta+'?clientId=bomerp-frontend', token=token)[0]
    # Solo agregamos URLs exactas: conserva PKCE, flujo de acceso, roles y configuración existentes.
    for campo, valor in [('redirectUris', origen+'/auth/callback'), ('webOrigins', origen)]:
        valores = cliente.setdefault(campo, [])
        if valor not in valores: valores.append(valor)
    atributos = cliente.setdefault('attributes', {})
    salidas = atributos.get('post.logout.redirect.uris', '').split('##')
    if origen+'/' not in salidas: salidas.append(origen+'/')
    atributos['post.logout.redirect.uris'] = '##'.join(v for v in salidas if v)
    llamada('PUT', ruta+'/'+cliente['id'], cliente, token)
    print('Retornos exactos de Wi-Fi configurados. Cuentas y segundo factor conservados.')

if __name__ == '__main__': configurar()
