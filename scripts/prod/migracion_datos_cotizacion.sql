-- Ejecutar como propietario JDREFRIGERACION antes de desplegar en producción.
-- Agrega campos opcionales. No cambia importes ni completa datos de proformas anteriores.
-- Se puede ejecutar más de una vez.
DECLARE
    PROCEDURE agregar(tabla VARCHAR2, columna VARCHAR2, tipo VARCHAR2) IS
        existe NUMBER;
    BEGIN
        SELECT COUNT(*) INTO existe FROM ALL_TAB_COLUMNS
        WHERE OWNER=SYS_CONTEXT('USERENV','CURRENT_SCHEMA') AND TABLE_NAME=tabla AND COLUMN_NAME=columna;
        IF existe=0 THEN EXECUTE IMMEDIATE 'ALTER TABLE '||tabla||' ADD ('||columna||' '||tipo||')'; END IF;
    END;
BEGIN
    agregar('PROFORMAS','COT_ATENCION','VARCHAR2(150 CHAR)');
    agregar('PROFORMAS','COT_REFERENCIA','VARCHAR2(250 CHAR)');
    agregar('PROFORMAS','COT_ALCANCE','VARCHAR2(2000 CHAR)');
    agregar('PROFORMAS','COT_EXCLUSIONES','VARCHAR2(2000 CHAR)');
    agregar('PROFORMAS','COT_PLAZO_ENTREGA','VARCHAR2(250 CHAR)');
    agregar('PROFORMAS','COT_PLAZO_EJECUCION','VARCHAR2(250 CHAR)');
    agregar('PROFORMAS','COT_GARANTIA','VARCHAR2(1000 CHAR)');
    agregar('PROFORMAS','COT_FIRMANTE','VARCHAR2(150 CHAR)');
    agregar('PROFORMAS','COT_CARGO','VARCHAR2(100 CHAR)');
    agregar('PROFORMAS','COT_FIRMA_IMAGEN','CLOB');
    agregar('ITEMS_PROFORMA','AMBIENTE','VARCHAR2(80 CHAR)');
    agregar('ITEMS_PROFORMA','UNIDAD_MEDIDA','VARCHAR2(30 CHAR)');
    agregar('ITEMS_PROFORMA','NOMBRE_COTIZADO','VARCHAR2(150 CHAR)');
    agregar('ITEMS_PROFORMA','DESCRIPCION_AMPLIADA','VARCHAR2(2000 CHAR)');
END;
/
