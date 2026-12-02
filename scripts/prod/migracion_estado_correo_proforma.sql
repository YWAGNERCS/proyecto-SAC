-- Seguimiento de envíos de proformas. Conserva el indicador histórico enviado_correo.
WHENEVER SQLERROR EXIT SQL.SQLCODE
DECLARE n NUMBER;
 PROCEDURE columna(nombre VARCHAR2,definicion VARCHAR2) IS
 BEGIN
 SELECT COUNT(*) INTO n FROM user_tab_columns WHERE table_name='PROFORMAS' AND column_name=nombre;
 IF n=0 THEN EXECUTE IMMEDIATE 'ALTER TABLE PROFORMAS ADD ('||nombre||' '||definicion||')'; END IF;
 END;
BEGIN
 columna('ULTIMO_ESTADO_CORREO','VARCHAR2(24)');
 columna('ULTIMO_INTENTO_CORREO','TIMESTAMP');
 columna('ULTIMO_DESTINATARIO_CORREO','VARCHAR2(320)');
END;
/
