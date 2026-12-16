"""Prepara HTTPS privado y un certificado público para el celular; no instala autoridades de confianza."""
import argparse
import hashlib
import ipaddress
import json
import os
from pathlib import Path
import re
import subprocess
import urllib.request
import zipfile

REPO = Path(__file__).resolve().parents[2]
VERSION = '2.11.9'
IMAGEN_CERTIFICADOS = 'eclipse-temurin:21-jre'

def origen_privado(ip, prefijo):
    direccion = ipaddress.IPv4Address(ip)
    permitidas = [ipaddress.ip_network(n) for n in ['10.0.0.0/8','172.16.0.0/12','192.168.0.0/16']]
    if not any(direccion in n for n in permitidas) or not 16 <= prefijo <= 30:
        raise ValueError('Indique la IPv4 privada de su Wi-Fi y un prefijo entre 16 y 30.')
    red = ipaddress.ip_network(f'{direccion}/{prefijo}', strict=False)
    if not any(red.subnet_of(n) for n in permitidas): raise ValueError('La red debe quedar dentro de RFC 1918.')
    return str(direccion), red

def descargar(url, destino):
    request=urllib.request.Request(url,headers={'User-Agent':'SGE-JD-HTTPS-local'})
    with urllib.request.urlopen(request,timeout=90) as response:
        destino.write_bytes(response.read())

def preparar(ip, prefijo, frontend):
    ip, red=origen_privado(ip,prefijo)
    runtime=REPO/'.lan';runtime.mkdir(exist_ok=True)
    cuenta=os.environ.get('USERDOMAIN','')+'\\'+os.environ['USERNAME']
    subprocess.run(['icacls',str(runtime),'/inheritance:r','/grant:r',cuenta+':(OI)(CI)F','*S-1-5-18:(OI)(CI)F','*S-1-5-32-544:(OI)(CI)F'],check=True,stdout=subprocess.DEVNULL)
    binario=runtime/'caddy.exe'
    if not binario.exists():
        archivo=f'caddy_{VERSION}_windows_amd64.zip'
        base=f'https://github.com/caddyserver/caddy/releases/download/v{VERSION}/'
        zip_path=runtime/archivo;sumas=runtime/'checksums.txt'
        descargar(base+f'caddy_{VERSION}_checksums.txt',sumas);descargar(base+archivo,zip_path)
        esperado=next(l.split()[0] for l in sumas.read_text().splitlines() if l.split()[-1].lstrip('*')==archivo)
        algoritmo = {64: 'sha256', 128: 'sha512'}.get(len(esperado))
        if not algoritmo or hashlib.new(algoritmo, zip_path.read_bytes()).hexdigest()!=esperado.lower():raise RuntimeError('La descarga no coincide con la suma oficial de Caddy.')
        with zipfile.ZipFile(zip_path) as z:
            binario.write_bytes(z.read('caddy.exe'))
        (runtime/'binario.json').write_text(json.dumps({'version':VERSION,'sha256':hashlib.sha256(binario.read_bytes()).hexdigest()}),encoding='utf-8')
    manifiesto=json.loads((runtime/'binario.json').read_text(encoding='utf-8'))
    if hashlib.sha256(binario.read_bytes()).hexdigest()!=manifiesto['sha256']:raise RuntimeError('El binario local de Caddy cambió; revisar antes de ejecutarlo.')
    def openssl(*args):
        return subprocess.run(['docker','run','--rm','-v',str(runtime)+':/certs','-w','/certs','--entrypoint','openssl',IMAGEN_CERTIFICADOS,*args],check=True,capture_output=True,text=True)
    raiz=runtime/'autoridad.crt'
    if raiz.exists():
        if (runtime/'red-ca.txt').read_text().strip()!=str(red):raise RuntimeError('La autoridad existente pertenece a otra red. Revise la preparación; no se reemplazará automáticamente.')
        openssl('x509','-in','autoridad.crt','-checkend','172800','-noout')
    else:
        (runtime/'raiz.cnf').write_text(f'''[req]
prompt=no
distinguished_name=dn
x509_extensions=ca
[dn]
CN=SGE-JD WiFi pruebas {red.network_address}
[ca]
basicConstraints=critical,CA:TRUE,pathlen:0
keyUsage=critical,keyCertSign,cRLSign
subjectKeyIdentifier=hash
nameConstraints=critical,permitted;IP:{red.network_address}/{red.netmask},excluded;DNS:.
''',encoding='ascii')
        openssl('req','-x509','-newkey','rsa:3072','-nodes','-sha256','-days','90','-config','raiz.cnf','-keyout','autoridad.key','-out','autoridad.crt')
        (runtime/'red-ca.txt').write_text(str(red),encoding='ascii')
    (runtime/'servidor.cnf').write_text(f'''[req]
prompt=no
distinguished_name=dn
[dn]
CN=SGE-JD WiFi {ip}
[servidor]
basicConstraints=critical,CA:FALSE
keyUsage=critical,digitalSignature,keyEncipherment
extendedKeyUsage=serverAuth
subjectAltName=IP:{ip}
authorityKeyIdentifier=keyid,issuer
''',encoding='ascii')
    openssl('req','-new','-newkey','rsa:2048','-nodes','-config','servidor.cnf','-keyout','servidor.key','-out','servidor.csr')
    openssl('x509','-req','-in','servidor.csr','-CA','autoridad.crt','-CAkey','autoridad.key','-CAcreateserial','-days','30','-sha256','-extfile','servidor.cnf','-extensions','servidor','-out','servidor.crt')
    openssl('verify','-CAfile','autoridad.crt','-verify_ip',ip,'servidor.crt')
    openssl('x509','-in','autoridad.crt','-outform','DER','-out','SGEJD-WiFi.crt')
    pagina=frontend/'dist/bomerp-frontend-lan/browser/index.html'
    if not pagina.is_file():raise RuntimeError('Compile primero el frontend con npx ng build --configuration lan.')
    scripts=re.findall(r'<script(?![^>]*\bsrc=)[^>]*>(.*?)</script>',pagina.read_text(encoding='utf-8'),re.S)
    import base64
    hashes=' '.join("'sha256-"+base64.b64encode(hashlib.sha256(s.encode()).digest()).decode()+"'" for s in scripts)
    plantilla=(REPO/'scripts/lan/Caddyfile.template').read_text(encoding='utf-8')
    for token,valor in {'@IP@':ip,'@RED@':str(red),'@RUNTIME@':runtime.as_posix(),'@FRONTEND@':frontend.as_posix(),'@HASHES@':hashes}.items():plantilla=plantilla.replace(token,valor)
    (runtime/'Caddyfile').write_text(plantilla,encoding='utf-8')
    subprocess.run([str(binario),'validate','--config',str(runtime/'Caddyfile'),'--adapter','caddyfile'],check=True,capture_output=True,text=True)
    gateway=subprocess.check_output(['docker','inspect','sge-jd-keycloak','--format','{{range .NetworkSettings.Networks}}{{.Gateway}} {{end}}'],text=True).split()
    proxies=','.join(str(ipaddress.IPv4Address(g))+'/32' for g in gateway)+',127.0.0.1/32,::1/128'
    (runtime/'keycloak.yml').write_text('services:\n  keycloak:\n    environment:\n      KC_PROXY_HEADERS: "xforwarded"\n      KC_HOSTNAME_STRICT: "false"\n      KC_PROXY_TRUSTED_ADDRESSES: "'+proxies+'"\n',encoding='utf-8')
    datos={'ip':ip,'red':str(red),'origen':f'https://{ip}:8443','frontend':str(frontend),'certificado':str(runtime/'SGEJD-WiFi.crt'),'versionCaddy':VERSION}
    (runtime/'acceso.json').write_text(json.dumps(datos,indent=2),encoding='utf-8')
    print(json.dumps(datos,ensure_ascii=False))

if __name__=='__main__':
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument('--ip',required=True);p.add_argument('--prefijo',type=int,default=24)
    p.add_argument('--frontend',type=Path,default=REPO.parent/'bomerp-frontend')
    a=p.parse_args();preparar(a.ip,a.prefijo,a.frontend.resolve())
