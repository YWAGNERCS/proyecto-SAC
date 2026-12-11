-- Selección por cotización. No modifica cotizaciones ni comprobantes existentes.
declare n number;
begin
  select count(*) into n from all_tab_columns where owner=sys_context('USERENV','CURRENT_SCHEMA')
    and table_name='PROFORMAS' and column_name='COT_DETRACCION';
  if n=0 then execute immediate 'alter table proformas add cot_detraccion varchar2(30 char)'; end if;
end;
/
