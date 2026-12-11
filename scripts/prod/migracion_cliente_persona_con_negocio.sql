-- Ejecutar en el esquema de la aplicacion. No cambia clientes ni documentos existentes.
whenever sqlerror exit failure
declare
  n number;
begin
  select count(*) into n from all_constraints
    where owner=sys_context('USERENV','CURRENT_SCHEMA') and table_name='CLIENTES'
      and constraint_name='CK_CLIENTES_TIPO';
  if n=0 then
    execute immediate 'alter table clientes add constraint ck_clientes_tipo check (tipo in (''PERSONA_NATURAL'',''EMPRESA'',''PERSONA_CON_NEGOCIO''))';
  end if;
  for c in (select constraint_name from all_constraints
      where owner=sys_context('USERENV','CURRENT_SCHEMA') and table_name='CLIENTES'
        and constraint_type='C' and constraint_name<>'CK_CLIENTES_TIPO'
        and lower(search_condition_vc) like '%tipo%'
        and search_condition_vc like '%PERSONA_NATURAL%'
        and search_condition_vc like '%EMPRESA%') loop
    execute immediate 'alter table clientes drop constraint '||dbms_assert.enquote_name(c.constraint_name);
  end loop;
end;
/
