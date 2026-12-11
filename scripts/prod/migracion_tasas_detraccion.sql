declare n number;
begin
  select count(*) into n from all_tables where owner=sys_context('USERENV','CURRENT_SCHEMA') and table_name='TASAS_DETRACCION';
  if n=0 then execute immediate 'create table tasas_detraccion (clasificacion varchar2(30 char) primary key, porcentaje number(5,2) not null, version number(19), actualizado_por varchar2(100 char), fecha_actualizacion timestamp, constraint ck_tasa_detraccion check (porcentaje>0 and porcentaje<=100))'; end if;
  select count(*) into n from all_tab_columns where owner=sys_context('USERENV','CURRENT_SCHEMA') and table_name='PROFORMAS' and column_name='COT_PORCENTAJE_DETRACCION';
  if n=0 then
    execute immediate 'alter table proformas add cot_porcentaje_detraccion number(5,2)';
    execute immediate 'update proformas set cot_porcentaje_detraccion = case cot_detraccion when ''CONSTRUCCION'' then 4 when ''ARRENDAMIENTO'' then 10 when ''NO_SUJETO'' then 0 else 12 end where cot_detraccion is not null';
  end if;
end;
/
commit;
