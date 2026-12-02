-- Carga adicional de desarrollo: 6 normales, 2 anuladas y 2 devoluciones parciales.
-- No borra datos. Comprobantes y notas SIMULADOS, sin envios externos.
whenever sqlerror exit failure rollback
set serveroutput on feedback off verify off linesize 220
alter session set container=FREEPDB1;
alter session set current_schema=JDREFRIGERACION;
declare
  marca constant varchar2(100):='demo-10-ventas-20261202';
  fecha constant date:=date '2026-12-02';
  cliente number; equipo number; material number; v number; detalle number;
  comp number; nc number; pago number; n number; anteriores number; stock_inicial number;
  numero_b number; numero_bc number; base number; total number; devuelto number;
  tipo varchar2(10); cliente_nombre varchar2(150); nombre_equipo varchar2(150); nombre_material varchar2(150);
  procedure exigir(condicion boolean,mensaje varchar2) is
  begin if not condicion then raise_application_error(-20901,mensaje); end if; end;
begin
  exigir(sys_context('USERENV','CON_NAME')='FREEPDB1','Solo desarrollo FREEPDB1');
  select count(*) into n from ventas where vendedor_nombre=marca;
  exigir(n=0,'Este lote ya fue cargado; no se duplicara');
  select count(*) into anteriores from ventas;
  select id,nombre into equipo,nombre_equipo from productos where nombre='[Demo] Aire acondicionado inverter 12000 BTU';
  select id,nombre,stock_actual into material,nombre_material,stock_inicial
    from productos where nombre='[Demo] Tuberia de cobre por metro' for update;
  exigir(stock_inicial>=55,'Stock insuficiente para las diez ventas');
  select ultimo_numero into numero_b from series_comprobante where serie='B001' for update;
  select ultimo_numero into numero_bc from series_comprobante where serie='BC01' for update;
  for i in 1..10 loop
    -- Clientes ficticios sin retencion para aislar estos escenarios de devolucion.
    select id,nombreorazon_social into cliente,cliente_nombre from (
      select id,nombreorazon_social,row_number() over(order by id) rn
      from clientes where nombreorazon_social like '[Demo]%' and agente_retencion=false
    ) where rn=i;
    tipo:=case when i in (2,4,6,7,8,9) then 'CREDITO' else 'CONTADO' end;
    base:=1800+30*i; total:=round(base*1.18,2);
    insert into ventas(fecha_venta,moneda,tipo_cambio,tipo_pago,dias_credito,fecha_limite_pago,
      estado_pago,estado,cliente_id,vendedor_nombre,tipo_deduccion,porcentaje_deduccion,
      monto_deduccion,credito_devoluciones,devuelta_totalmente)
    values(fecha,'SOLES',3.75,tipo,case when tipo='CREDITO' then 30 end,
      case when tipo='CREDITO' then fecha+30 end,case when tipo='CONTADO' then 'PAGADO' else 'PENDIENTE' end,
      'REGISTRADA',cliente,marca,'NINGUNA',0,0,0,false) returning id into v;
    insert into detalle_venta(cantidad,precio_unitario,producto_id,venta_id,descuento_porcentaje,
      costo_unitario,descripcion,precio_catalogo)
    values(1,1800,equipo,v,0,1500,nombre_equipo,1800);
    insert into detalle_venta(cantidad,precio_unitario,producto_id,venta_id,descuento_porcentaje,
      costo_unitario,descripcion,precio_catalogo)
    values(i,30,material,v,0,25,nombre_material,30) returning id into detalle;
    update productos set stock_actual=stock_actual-i where id=material;
    numero_b:=numero_b+1;
    insert into comprobantes(estado_sunat,fecha_emision,numero,serie,tipo,total,venta_id,
      sunat_codigo,sunat_mensaje,sunat_intentos,receptor_nombre,receptor_direccion,reemplazado,ambiente_emision)
    values('ACEPTADO',fecha,lpad(numero_b,8,'0'),'B001','BOLETA',total,v,0,
      'SIMULADO: lote 10 ventas. Sin envio ni validez tributaria.',0,cliente_nombre,
      'Direccion ficticia de pruebas',false,'SIMULADO') returning id into comp;
    update ventas set comprobante_id=comp where id=v;
    if tipo='CONTADO' then
      insert into cobros(fecha_cobro,metodo_pago,moneda,monto_total,referencia,cliente_id,estado,registrado_por,notas)
      values(fecha,'TRANSFERENCIA','SOLES',total,marca||'-'||i,cliente,'VIGENTE','demo','Pago ficticio de prueba') returning id into pago;
      insert into detalle_cobro(monto,cobro_id,venta_id) values(total,pago,v);
    end if;
    devuelto:=0;
    if i in (7,8,9,10) then
      devuelto:=case when i in (7,8) then total else round(30*i*1.18,2) end;
      numero_bc:=numero_bc+1;
      insert into notas_credito(estado_sunat,fecha_emision,motivo,numero,serie,total,comprobante_id,
        sunat_codigo,sunat_mensaje,sunat_intentos,ambiente_emision,codigo_motivo,registrado_por)
      values('ACEPTADO',fecha,case when i in (7,8) then 'PRUEBA: anulacion completa por cancelacion del cliente'
        else 'PRUEBA: devuelve tuberia y conserva el aire acondicionado' end,
        lpad(numero_bc,8,'0'),'BC01',devuelto,comp,0,'SIMULADO: sin envio ni validez tributaria',0,
        'SIMULADO',case when i in (7,8) then '01' else '07' end,'demo') returning id into nc;
      update productos set stock_actual=stock_actual+i where id=material;
      if i in (7,8) then
        update ventas set estado='ANULADA',fecha_anulacion=fecha,anulado_por='demo',
          motivo_anulacion='PRUEBA lote 10: cancelacion completa del cliente' where id=v;
      else
        insert into lineas_nota_credito(nota_id,orden,detalle_venta_id,descripcion,unidad_medida,cantidad,base,reingresar_stock)
        values(nc,0,detalle,nombre_material,'NIU',i,30*i,true);
        update ventas set credito_devoluciones=devuelto where id=v;
        if tipo='CONTADO' then
          insert into devoluciones(venta_id,cliente_id,moneda,monto,estado,fecha_anulacion,referencia,notas)
          values(v,cliente,'SOLES',devuelto,'PENDIENTE',fecha,marca||'-reembolso',
            'PRUEBA: reembolsar solo la tuberia; el cliente conserva el equipo');
        end if;
      end if;
    end if;
    dbms_output.put_line('Caso '||i||' | Venta #'||v||' | B001-'||lpad(numero_b,8,'0')||
      ' | '||tipo||' | Original S/ '||total||' | Vigente S/ '||(total-devuelto)||
      ' | '||case when i in (7,8) then 'ANULADA' when i in (9,10) then 'DEVOLUCION TUBERIA; CONSERVA EQUIPO' else 'NORMAL' end);
  end loop;
  update series_comprobante set ultimo_numero=numero_b where serie='B001';
  update series_comprobante set ultimo_numero=numero_bc where serie='BC01';
  select count(*) into n from ventas; exigir(n=anteriores+10,'Deben agregarse diez ventas');
  select count(*) into n from ventas where vendedor_nombre=marca and estado='ANULADA'; exigir(n=2,'Dos anuladas');
  select count(*) into n from ventas where vendedor_nombre=marca and credito_devoluciones>0 and estado='REGISTRADA';
  exigir(n=2,'Dos devoluciones parciales activas');
  select count(*) into n from detalle_venta d join ventas v on v.id=d.venta_id where v.vendedor_nombre=marca;
  exigir(n=20,'Cada venta conserva sus dos lineas originales');
  select count(*) into n from notas_credito nc join comprobantes c on c.id=nc.comprobante_id
    join ventas v on v.id=c.venta_id where v.vendedor_nombre=marca;
  exigir(n=4,'Cuatro notas de credito');
  select stock_actual into n from productos where id=material;
  exigir(n=stock_inicial-21,'Stock final debe reflejar seis ventas de tuberia y cuatro reintegros');
  commit;
  dbms_output.put_line('COMMIT: 10 ventas adicionales verificadas. Ningun envio externo.');
exception when others then rollback; raise;
end;
/
exit
