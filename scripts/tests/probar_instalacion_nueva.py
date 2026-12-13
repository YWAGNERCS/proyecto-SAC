"""Prueba Oracle real, opcional y aislada. Uso: python scripts/tests/probar_instalacion_nueva.py --contenedor <oracle>."""
from pathlib import Path
import subprocess,secrets,string,re,argparse

parser=argparse.ArgumentParser(description='Verifica el esquema nuevo en un usuario Oracle temporal aislado; nunca borra datos de JDREFRIGERACION.')
parser.add_argument('--contenedor',required=True,help='Contenedor Oracle de prueba ya iniciado')
args=parser.parse_args()
R=Path(__file__).resolve().parents[2];OUT=R/'target'/'verificacion-instalacion'
OUT.mkdir(parents=True,exist_ok=True)
USUARIO='SGEJD_VALIDACION_INSTALACION'
clave='V'+''.join(secrets.choice(string.ascii_letters+string.digits) for _ in range(28))
def ejecutar(sql,sys=False):
    base=['docker','exec','-i','-e','NLS_LANG=AMERICAN_AMERICA.AL32UTF8',args.contenedor,'sqlplus','-s','-l']
    base+=['/','as','sysdba'] if sys else ['/nolog']
    if not sys:sql='set echo off verify off\nconnect '+USUARIO+'/"'+clave+'"@//localhost:1521/FREEPDB1\n'+sql
    p=subprocess.run(base,input=sql,text=True,capture_output=True,encoding='utf-8',errors='replace')
    return p
comienzo=ejecutar("set heading off feedback off pages 0\nalter session set container=FREEPDB1;\nselect count(*) from dba_users where username='"+USUARIO+"';\nexit\n",True)
assert comienzo.returncode==0 and comienzo.stdout.strip()=='0','El usuario temporal ya existe; no modificarlo.'
creado=False
try:
    p=ejecutar("set echo off verify off\nwhenever sqlerror exit failure\nalter session set container=FREEPDB1;\ncreate user "+USUARIO+' identified by "'+clave+'" default tablespace users quota 64M on users;\nexit\n',True)
    assert p.returncode==0 and not re.search(r'ORA-|SP2-|PLS-',p.stdout+p.stderr),'No se creó el esquema aislado'
    creado=True
    p=ejecutar('whenever sqlerror exit failure\nalter session set container=FREEPDB1;\ngrant create session,create table,create sequence,create trigger,create procedure,create view to '+USUARIO+';\nexit\n',True)
    assert p.returncode==0,'No se asignaron los permisos del esquema temporal'
    subprocess.run(['docker','cp',str(R/'scripts/prod'),args.contenedor+':/tmp/sgejd-verificacion-sql'],check=True,capture_output=True)
    p=ejecutar('whenever sqlerror exit failure rollback\n@/tmp/sgejd-verificacion-sql/esquema_jdrefrigeracion.sql\n')
    (OUT/'esquema-nuevo-aislado.log').write_text(p.stdout+p.stderr,encoding='utf-8')
    assert p.returncode==0 and not re.search(r'ORA-|SP2-|PLS-',p.stdout+p.stderr),'Fallo de esquema inicial en propietario aislado'
    original=(R/'scripts/prod/migracion_condiciones_pago_emision.sql').read_text(encoding='utf-8')
    ausentes=original.replace('ROL_SGEJD_OPERACION','ROL_SGEJD_PRUEBA_NO_EXISTE_1').replace('ROL_SGEJD_CONSULTA','ROL_SGEJD_PRUEBA_NO_EXISTE_2')
    p=ejecutar('whenever sqlerror exit failure rollback\n'+ausentes+'\n'+original+'\n'+original+'\nexit\n')
    assert p.returncode==0 and not re.search(r'ORA-|SP2-|PLS-',p.stdout+p.stderr),'Fallo con roles ausentes o al repetir'
    stock=(R/'scripts/prod/migracion_stock_equipos.sql').read_text(encoding='utf-8')
    # Simula el tipo antiguo en el esquema temporal y comprueba el guardado de datos.
    p=ejecutar('whenever sqlerror exit failure rollback\nalter table productos modify(control_stock NUMBER(1));\n'+stock+'\n'+stock+'\nexit\n')
    assert p.returncode==0 and not re.search(r'ORA-|SP2-|PLS-',p.stdout+p.stderr),'No convierte la columna vacía o no es repetible'
    p=ejecutar('whenever sqlerror exit failure rollback\nalter table productos modify(control_stock NUMBER(1));\ninsert into productos(nombre,sector,costo_base,margen_porcentaje,moneda,control_stock,visible_en_catalogo) values (\'Prueba aislada\',\'SERVICIO\',1,0,\'SOLES\',1,FALSE);\ncommit;\n'+stock+'\nexit\n')
    (OUT/'stock-protege-datos.log').write_text(p.stdout+p.stderr,encoding='utf-8')
    assert 'ORA-20043' in p.stdout and 'contiene datos' in p.stdout,'No protegió la columna con datos'
    p=ejecutar('set heading off feedback off pages 0\nselect control_stock from productos where nombre=\'Prueba aislada\';\nexit\n')
    assert p.returncode==0 and p.stdout.strip()=='1','Se alteró el valor original'
    print('Verificado: esquema inicial completo como propietario sin permisos DBA; migración repetible con roles ausentes y existentes; conversión de columna vacía y rechazo sin cambiar datos antiguos.')
finally:
    if creado:
        # Solo se elimina el esquema temporal creado en esta ejecución. Nunca JDREFRIGERACION.
        p=ejecutar("whenever sqlerror exit failure\nalter session set container=FREEPDB1;\ndrop user SGEJD_VALIDACION_INSTALACION cascade;\nexit\n",True)
        assert p.returncode==0,'No se eliminó el esquema temporal: revisar antes de finalizar'
        print('Esquema temporal eliminado; datos de JDREFRIGERACION sin modificar.')
